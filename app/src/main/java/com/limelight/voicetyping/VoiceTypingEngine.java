package com.limelight.voicetyping;

import com.limelight.LimeLog;
import com.limelight.binding.audio.MicrophoneCaptureManager;
import com.limelight.phonekeyboard.Clock;
import com.limelight.phonekeyboard.SpecialKey;
import com.limelight.phonekeyboard.TextSplitter;
import com.limelight.phonekeyboard.TypingAction;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/**
 * Runs voice typing during a stream: microphone audio from the capture tap goes through the
 * {@link Downsampler} and {@link Segmenter} to the {@link DictationMachine}, utterances go to the
 * transcription server one at a time, and a sent message is typed through the {@link Typist}.
 *
 * <p>The capture thread only copies each buffer into a bounded queue (the oldest buffer is
 * dropped when it is full), so it never waits on voice typing. One worker thread does the audio
 * work, the machine and its 100 ms tick; one transcription thread talks to the server. Nothing is
 * typed after {@link #stop()} returns. Transcript text is never logged.
 */
public final class VoiceTypingEngine {
    /** Turns one utterance into text; blocking. */
    public interface Transcriber {
        TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt) throws IOException;
    }

    /** Told when the server becomes unreachable and when it answers again. */
    public interface ProblemDisplay {
        void setServerProblem(boolean unreachable);
    }

    /** Types a sent message as one task, so nothing interleaves with it. */
    public interface Typist {
        boolean type(List<TypingAction> actions);
    }

    /** Capture buffers waiting for the worker (50 × 40 ms). */
    static final int PCM_QUEUE_CHUNKS = 50;
    /** Utterances waiting for the server; when full, the newest fails. */
    static final int TRANSCRIPTION_QUEUE = 4;
    static final long TICK_MS = 100;
    static final long MIN_BACKOFF_MS = 1000;
    static final long MAX_BACKOFF_MS = 30_000;
    private static final long STOP_JOIN_MS = 500;
    private static final OverlayState IDLE = new OverlayState(OverlayState.Mode.IDLE, null, "", 0);

    private static final class Chunk {
        final short[] pcm48k;
        final long capturedAtMs;

        Chunk(short[] pcm48k, long capturedAtMs) {
            this.pcm48k = pcm48k;
            this.capturedAtMs = capturedAtMs;
        }
    }

    private static final class Job {
        final long seq;
        final short[] pcm16k;
        final String lang;
        final String prompt;

        Job(long seq, short[] pcm16k, String lang, String prompt) {
            this.seq = seq;
            this.pcm16k = pcm16k;
            this.lang = lang;
            this.prompt = prompt;
        }
    }

    /** A finished job: a result, or a failure with the server error (null when not sent). */
    private static final class Outcome {
        final long seq;
        final TranscriptionResult result;
        final String error;

        Outcome(long seq, TranscriptionResult result, String error) {
            this.seq = seq;
            this.result = result;
            this.error = error;
        }
    }

    /**
     * Everything one start()..stop() run owns. A run's threads only touch their own session, so a
     * transcription still blocked on the network after stop() can't reach a later run.
     */
    private final class Session implements DictationMachine.Output, Segmenter.Listener {
        final ArrayBlockingQueue<Chunk> chunks = new ArrayBlockingQueue<>(PCM_QUEUE_CHUNKS);
        final ArrayBlockingQueue<Job> jobs = new ArrayBlockingQueue<>(TRANSCRIPTION_QUEUE);
        final ConcurrentLinkedQueue<Outcome> outcomes = new ConcurrentLinkedQueue<>();
        final DictationMachine machine = new DictationMachine(this);
        final Downsampler downsampler = new Downsampler();
        final Segmenter segmenter = new Segmenter(detector, this);
        /** Guarded by {@link #lock}; once true, nothing is typed or reported. */
        boolean stopped;
        Thread worker;
        Thread transcription;

        // Worker thread only.
        long nextTickMs;
        boolean messageOpen;
        /** Last server error; null after a successful transcription. */
        String serverProblem;
        boolean serverTooOld;
        /** What the problem display was last told; guarded by {@link #lock}. */
        boolean problemShown;

        // Transcription thread only.
        long backoffMs;
        long retryAtMs = Long.MIN_VALUE;

        @Override
        public void onSpeechStart(long nowMs, double rms) {
            machine.onSpeechStart(nowMs, rms >= SafetyGates.MIN_COMMAND_RMS);
        }

        @Override
        public void onUtterance(Utterance u) {
            if (!machine.shouldTranscribe(u.speechMs)) return; // long speech while idle stays here
            String lang = machine.forcedLanguage();
            long seq = machine.onUtteranceQueued(u.endedAtMs, u.speechMs, u.rms);
            String prompt = "en".equals(lang) ? WhisperClient.PROMPT_EN : WhisperClient.PROMPT_IT;
            if (!jobs.offer(new Job(seq, u.pcm16k, lang, prompt))) {
                machine.onFailure(seq, clock.nowMs());
            }
        }

        @Override
        public void showOverlay(OverlayState s) {
            synchronized (lock) {
                if (stopped) return;
            }
            overlay.showOverlay(s);
            if (isLasting(s.mode)) {
                messageOpen = s.mode != OverlayState.Mode.IDLE;
                publishStatus(this);
            }
        }

        @Override
        public void send(String text) {
            List<TypingAction> actions = new ArrayList<>();
            TypingAction enter = TypingAction.key(SpecialKey.ENTER.vk(), false);
            if (enterFirst) actions.add(enter);
            actions.addAll(TextSplitter.split(text));
            actions.add(enter);
            synchronized (lock) {
                if (stopped) return;
                if (!typist.type(actions)) LimeLog.warning("Voice typing: no stream to type into");
            }
        }
    }

    private final SpeechDetector detector;
    private final Transcriber transcriber;
    private final Typist typist;
    private final VoiceTypingState state;
    private final DictationMachine.Output overlay;
    private final Clock clock;
    private final boolean threaded;
    private final Object lock = new Object();
    private final MicrophoneCaptureManager.PcmTap tap = this::onPcm;

    private volatile Session session;
    private volatile boolean enterFirst;
    private volatile ProblemDisplay problemDisplay;

    /**
     * {@code overlay} only gets {@link DictationMachine.Output#showOverlay}; the engine does the
     * typing. Times from {@code clock} must be monotonic.
     */
    public VoiceTypingEngine(SpeechDetector detector, Transcriber transcriber, Typist typist,
                             VoiceTypingState state, DictationMachine.Output overlay, Clock clock) {
        this(detector, transcriber, typist, state, overlay, clock, true);
    }

    /** {@code threaded} false runs no threads: tests drive the queues with {@link #drainForTest}. */
    VoiceTypingEngine(SpeechDetector detector, Transcriber transcriber, Typist typist,
                      VoiceTypingState state, DictationMachine.Output overlay, Clock clock,
                      boolean threaded) {
        this.detector = detector;
        this.transcriber = transcriber;
        this.typist = typist;
        this.state = state;
        this.overlay = overlay;
        this.clock = clock;
        this.threaded = threaded;
    }

    /** The tap to set on the capture manager. It ignores audio while the engine is stopped. */
    public MicrophoneCaptureManager.PcmTap tap() {
        return tap;
    }

    /** Where to show server problems besides the status (e.g. the overlay); may be null. */
    public void setProblemDisplay(ProblemDisplay display) {
        problemDisplay = display;
    }

    /** Press Enter before typing a message (to open the game chat). */
    public void setEnterFirst(boolean on) {
        enterFirst = on;
    }

    /** Starts listening with a fresh machine and segmenter. No-op while already started. */
    public synchronized void start() {
        if (session != null) return;
        detector.reset();
        Session s = new Session();
        s.nextTickMs = clock.nowMs() + TICK_MS;
        session = s;
        overlay.showOverlay(IDLE);
        publishStatus(s);
        if (!threaded) return;
        s.worker = new Thread(() -> runWorker(s), "VoiceTypingWorker");
        s.transcription = new Thread(() -> runTranscription(s), "VoiceTypingTranscribe");
        s.worker.start();
        s.transcription.start();
    }

    /**
     * Stops listening and drops the open message: nothing is typed after this returns. Results
     * still in flight are ignored. Reports status OFF.
     */
    public synchronized void stop() {
        Session s = session;
        if (s == null) return;
        session = null;
        synchronized (lock) {
            s.stopped = true;
            state.setStatus(VoiceTypingState.Status.OFF, null);
        }
        if (s.worker != null) {
            s.worker.interrupt();
            s.transcription.interrupt();
            try {
                s.worker.join(STOP_JOIN_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        detector.reset();
        overlay.showOverlay(IDLE);
    }

    /** Capture thread: copy and return. */
    private void onPcm(short[] buf, int count) {
        Session s = session;
        if (s == null || count <= 0) return;
        Chunk c = new Chunk(Arrays.copyOf(buf, count), clock.nowMs());
        if (!s.chunks.offer(c)) {
            s.chunks.poll(); // drop the oldest rather than wait
            s.chunks.offer(c);
        }
    }

    private void runWorker(Session s) {
        // Below the stream's threads: under load, audio is dropped rather than the stream slowed.
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        while (!isStopped(s)) {
            try {
                long wait = Math.max(0, s.nextTickMs - clock.nowMs());
                Chunk c = s.chunks.poll(wait, TimeUnit.MILLISECONDS);
                if (isStopped(s)) break;
                if (c != null) process(s, c);
                applyOutcomes(s);
                long now = clock.nowMs();
                if (now >= s.nextTickMs) {
                    s.machine.tick(now);
                    s.nextTickMs = now + TICK_MS;
                }
            } catch (InterruptedException e) {
                break;
            } catch (RuntimeException e) {
                LimeLog.warning("Voice typing worker error: " + e.getClass().getSimpleName());
            }
        }
    }

    private void runTranscription(Session s) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        while (!isStopped(s)) {
            try {
                transcribe(s, s.jobs.take());
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private void process(Session s, Chunk c) {
        short[] pcm16k = s.downsampler.push(c.pcm48k, c.pcm48k.length);
        s.segmenter.push(pcm16k, pcm16k.length, c.capturedAtMs);
    }

    /**
     * Sends one utterance. While failures continue, utterances are not sent until the backoff
     * (1 s, doubling to 30 s) has passed since the last failure; those fail without a request.
     */
    private void transcribe(Session s, Job j) {
        if (clock.nowMs() < s.retryAtMs) {
            s.outcomes.add(new Outcome(j.seq, null, null));
            return;
        }
        try {
            TranscriptionResult r = transcriber.transcribe(j.pcm16k, j.lang, j.prompt);
            s.backoffMs = 0;
            s.retryAtMs = Long.MIN_VALUE;
            s.outcomes.add(new Outcome(j.seq, r, null));
        } catch (IOException | RuntimeException e) {
            s.backoffMs = s.backoffMs == 0 ? MIN_BACKOFF_MS : Math.min(s.backoffMs * 2, MAX_BACKOFF_MS);
            s.retryAtMs = clock.nowMs() + s.backoffMs;
            String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            LimeLog.warning("Voice typing: transcription failed (" + e.getClass().getSimpleName()
                    + "), next try in " + s.backoffMs + " ms");
            s.outcomes.add(new Outcome(j.seq, null, reason));
        }
    }

    /** Worker thread: hands finished transcriptions to the machine, in arrival order. */
    private boolean applyOutcomes(Session s) {
        boolean any = false;
        for (Outcome o; (o = s.outcomes.poll()) != null; ) {
            any = true;
            long now = clock.nowMs();
            if (o.result != null) {
                s.serverProblem = null;
                s.serverTooOld = !o.result.hasConfidence();
                publishStatus(s);
                s.machine.onResult(o.seq, now, o.result);
            } else {
                if (o.error != null) {
                    s.serverProblem = o.error;
                    publishStatus(s);
                }
                s.machine.onFailure(o.seq, now);
            }
        }
        return any;
    }

    private void publishStatus(Session s) {
        VoiceTypingState.Status status;
        String detail = null;
        if (s.serverProblem != null) {
            status = VoiceTypingState.Status.SERVER_PROBLEM;
            detail = s.serverProblem;
        } else if (s.messageOpen) {
            status = VoiceTypingState.Status.MESSAGE_OPEN;
        } else if (s.serverTooOld) {
            status = VoiceTypingState.Status.SERVER_TOO_OLD;
        } else {
            status = VoiceTypingState.Status.LISTENING;
        }
        boolean problem = s.serverProblem != null;
        synchronized (lock) {
            if (s.stopped) return;
            state.setStatus(status, detail);
            ProblemDisplay display = problemDisplay;
            if (problem != s.problemShown && display != null) display.setServerProblem(problem);
            s.problemShown = problem;
        }
    }

    private boolean isStopped(Session s) {
        synchronized (lock) {
            return s.stopped;
        }
    }

    private static boolean isLasting(OverlayState.Mode m) {
        return m == OverlayState.Mode.IDLE || m == OverlayState.Mode.OPEN
                || m == OverlayState.Mode.TRANSCRIBING || m == OverlayState.Mode.COUNTDOWN;
    }

    /** Test hook: processes every queue on the calling thread until idle, then ticks once. */
    void drainForTest() {
        Session s = session;
        if (s == null) return;
        boolean work = true;
        while (work) {
            work = false;
            for (Chunk c; (c = s.chunks.poll()) != null; ) {
                process(s, c);
                work = true;
            }
            for (Job j; (j = s.jobs.poll()) != null; ) {
                transcribe(s, j);
                work = true;
            }
            if (applyOutcomes(s)) work = true;
        }
        s.machine.tick(clock.nowMs());
    }

    int queuedChunksForTest() {
        Session s = session;
        return s == null ? 0 : s.chunks.size();
    }

    short[] oldestQueuedChunkForTest() {
        return session.chunks.peek().pcm48k;
    }
}
