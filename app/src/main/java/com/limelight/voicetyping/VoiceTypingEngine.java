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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs voice typing during a stream: microphone audio from the capture tap goes through the
 * {@link Downsampler} and {@link Segmenter} to the {@link DictationMachine}, utterances go to the
 * transcription server one at a time, and a sent message is typed through the {@link Typist}.
 *
 * <p>The capture thread only copies each buffer into a bounded queue (the oldest buffer is
 * dropped when it is full), so it never waits on voice typing. One worker thread does the audio
 * work, the machine and its 100 ms tick; one transcription thread talks to the server. The worker
 * processes all queued audio before each tick, so a countdown never ends on audio it hasn't
 * looked at yet, and lost audio stops a running countdown. Nothing is typed after {@link #stop()}
 * returns. One tuning line is logged per utterance; transcript text is never logged.
 */
public final class VoiceTypingEngine {
    /**
     * Logs the words of command-length phrases, for tuning the keywords. Off by default; only
     * debug builds turn it on. Dictated messages are never logged.
     */
    public static volatile boolean logShortPhraseText = false;

    /** Turns one utterance into text; blocking. */
    public interface Transcriber {
        TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt) throws IOException;
    }

    /**
     * Optional for a {@link Transcriber} that must find its server first. The engine finds it on
     * its transcription thread when a run starts, and again (with the failure backoff) whenever
     * {@link #hasServer()} turns false after a failed transcription.
     */
    public interface ServerFinder {
        /** Finds the server; blocking. The message of a failure is shown as the server problem. */
        void findServer() throws IOException;

        /** False until the server is found, and again after a connection failure. */
        boolean hasServer();

        /** Status detail while a search runs (no server problem shown), e.g. "Searching…". */
        String searchNote();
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

    /** Sequence id of an outcome that only reports finding the server, not an utterance. */
    private static final long FIND_SERVER = -1;
    /** Sequence id of an outcome that reports a search starting; its error is the search note. */
    private static final long SEARCHING = -2;

    /**
     * A finished job: a result, or a failure with the server error (null when not sent). With
     * seq {@link #FIND_SERVER}: the server was found (no error) or not (error). With seq
     * {@link #SEARCHING}: a search started (error holds the note to show).
     */
    private static final class Outcome {
        final long seq;
        final TranscriptionResult result;
        final String error;
        /** Time the request took, or -1 when it was not sent. */
        final long latencyMs;

        Outcome(long seq, TranscriptionResult result, String error, long latencyMs) {
            this.seq = seq;
            this.result = result;
            this.error = error;
            this.latencyMs = latencyMs;
        }
    }

    /** Tuning data of one utterance, logged once when it is applied. Never any text. */
    private static final class UtteranceLog {
        final int speechMs;
        final double rms;
        final double onsetRms;
        final int loudAfterMs;
        /** Handed to the transcription thread (the queue had room). */
        boolean queued;
        /** The transcription thread finished with it before it was applied. */
        boolean answered;
        long latencyMs = -1;

        UtteranceLog(Utterance u) {
            speechMs = u.speechMs;
            rms = u.rms;
            onsetRms = u.onsetRms;
            loudAfterMs = u.loudAfterMs;
        }

        /** sent: yes, no, or unanswered (applied, e.g. timed out, before the server answered). */
        String line(String outcome, boolean trusted) {
            String sent = !queued ? "no" : !answered ? "unanswered" : latencyMs >= 0 ? "yes" : "no";
            return "Voice typing utterance: speech=" + speechMs + "ms rms=" + Math.round(rms)
                    + " onsetRms=" + Math.round(onsetRms)
                    + " loudAt=" + (loudAfterMs < 0 ? "none" : loudAfterMs + "ms")
                    + " sent=" + sent + " outcome=" + outcome
                    + " trusted=" + (trusted ? "yes" : "no")
                    + " latency=" + (latencyMs < 0 ? "none" : latencyMs + "ms");
        }
    }

    /**
     * Everything one start()..stop() run owns. A run's threads only touch their own session, so a
     * transcription still blocked on the network after stop() can't reach a later run.
     */
    private final class Session implements DictationMachine.Output, Segmenter.Listener,
            DictationMachine.AppliedListener {
        final ArrayBlockingQueue<Chunk> chunks = new ArrayBlockingQueue<>(PCM_QUEUE_CHUNKS);
        /** Set by the capture thread when it drops a buffer; taken by the worker. */
        final AtomicBoolean audioDropped = new AtomicBoolean();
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
        /** Shown as the detail while a server search runs and no problem is shown; else null. */
        String serverNote;
        boolean serverTooOld;
        /** What the problem display was last told; guarded by {@link #lock}. */
        boolean problemShown;
        /** Utterances queued for the machine and not yet applied, by sequence id. */
        final HashMap<Long, UtteranceLog> logs = new HashMap<>();

        // Transcription thread only.
        /** The server must be found before the next request. */
        boolean findServer;
        long backoffMs;
        long retryAtMs = Long.MIN_VALUE;

        @Override
        public void onSpeechStart(long nowMs, double rms) {
            machine.onSpeechStart(nowMs, rms >= SafetyGates.MIN_COMMAND_RMS);
        }

        @Override
        public void onLoudSpeech(long nowMs) {
            machine.onSpeechStart(nowMs, true);
        }

        @Override
        public void onUtterance(Utterance u) {
            UtteranceLog log = new UtteranceLog(u);
            if (!machine.shouldTranscribe(u.speechMs)) { // long speech while idle stays here
                LimeLog.info(log.line("ignored-idle", false));
                return;
            }
            String lang = machine.forcedLanguage();
            long seq = machine.onUtteranceQueued(u.endedAtMs, u.speechMs, u.rms);
            logs.put(seq, log);
            String prompt = "en".equals(lang) ? WhisperClient.PROMPT_EN : WhisperClient.PROMPT_IT;
            log.queued = jobs.offer(new Job(seq, u.pcm16k, lang, prompt));
            if (!log.queued) machine.onFailure(seq, clock.nowMs());
        }

        @Override
        public void onApplied(long seq, DictationMachine.Applied what, boolean trusted) {
            UtteranceLog log = logs.remove(seq);
            if (log == null) return;
            LimeLog.info(log.line(what.name().toLowerCase(Locale.ROOT).replace('_', '-'), trusted));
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
    /** The transcriber, when it finds its server itself; else null. */
    private final ServerFinder finder;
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
        this.finder = transcriber instanceof ServerFinder ? (ServerFinder) transcriber : null;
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

    /**
     * Starts listening with a fresh machine and segmenter, and clears the problem display (a
     * new run has no server problem yet). No-op while already started: a problem shown stays.
     */
    public synchronized void start() {
        if (session != null) return;
        detector.reset();
        Session s = new Session();
        s.machine.setAppliedListener(s);
        s.nextTickMs = clock.nowMs() + TICK_MS;
        s.findServer = finder != null; // also checks a cached server still answers
        synchronized (lock) {
            ProblemDisplay display = problemDisplay;
            if (display != null) display.setServerProblem(false);
            s.problemShown = false;
        }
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
            s.audioDropped.set(true);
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
                workerPass(s, c);
            } catch (InterruptedException e) {
                break;
            } catch (RuntimeException e) {
                LimeLog.warning("Voice typing worker error: " + e.getClass().getSimpleName());
            }
        }
    }

    /**
     * One worker pass: all queued audio (starting with {@code first}, may be null), then lost
     * audio, then finished transcriptions, then the tick when it is due. Audio comes first so the
     * tick that would end a countdown sees every speech start captured before it.
     */
    private void workerPass(Session s, Chunk first) {
        for (Chunk c = first; c != null && !isStopped(s); c = s.chunks.poll()) {
            process(s, c);
        }
        if (s.audioDropped.getAndSet(false)) s.machine.onAudioLost(clock.nowMs());
        applyOutcomes(s);
        long now = clock.nowMs();
        if (now >= s.nextTickMs) {
            s.machine.tick(now);
            s.nextTickMs = now + TICK_MS;
        }
    }

    private void runTranscription(Session s) {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        while (!isStopped(s)) {
            try {
                Job j;
                if (s.findServer) {
                    // retryAtMs is Long.MIN_VALUE when not backing off: don't subtract from it.
                    long now = clock.nowMs();
                    if (s.retryAtMs == Long.MIN_VALUE || now >= s.retryAtMs) {
                        findServer(s);
                        continue;
                    }
                    // Utterances meanwhile fail without a request (still in the backoff).
                    j = s.jobs.poll(s.retryAtMs - now, TimeUnit.MILLISECONDS);
                    if (j == null) continue;
                } else {
                    j = s.jobs.take();
                }
                transcribe(s, j);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    /**
     * Transcription thread: asks the transcriber to find its server. A failure backs off like a
     * failed transcription and is shown as the server problem; success clears the problem.
     */
    private void findServer(Session s) {
        s.outcomes.add(new Outcome(SEARCHING, null, finder.searchNote(), -1));
        try {
            finder.findServer();
            s.findServer = false;
            s.backoffMs = 0;
            s.retryAtMs = Long.MIN_VALUE;
            s.outcomes.add(new Outcome(FIND_SERVER, null, null, -1));
        } catch (IOException | RuntimeException e) {
            s.backoffMs = nextBackoff(s.backoffMs);
            s.retryAtMs = clock.nowMs() + s.backoffMs;
            LimeLog.warning("Voice typing: no server yet (" + e.getClass().getSimpleName()
                    + "), next try in " + s.backoffMs + " ms");
            s.outcomes.add(new Outcome(FIND_SERVER, null, reason(e), -1));
        }
    }

    private static long nextBackoff(long backoffMs) {
        return backoffMs == 0 ? MIN_BACKOFF_MS : Math.min(backoffMs * 2, MAX_BACKOFF_MS);
    }

    private static String reason(Exception e) {
        return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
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
        long startMs = clock.nowMs();
        if (startMs < s.retryAtMs) {
            s.outcomes.add(new Outcome(j.seq, null, null, -1));
            return;
        }
        try {
            TranscriptionResult r = transcriber.transcribe(j.pcm16k, j.lang, j.prompt);
            s.backoffMs = 0;
            s.retryAtMs = Long.MIN_VALUE;
            s.outcomes.add(new Outcome(j.seq, r, null, clock.nowMs() - startMs));
        } catch (IOException | RuntimeException e) {
            s.backoffMs = nextBackoff(s.backoffMs);
            s.retryAtMs = clock.nowMs() + s.backoffMs;
            if (finder != null && !finder.hasServer()) s.findServer = true; // lost: find it again
            LimeLog.warning("Voice typing: transcription failed (" + e.getClass().getSimpleName()
                    + "), next try in " + s.backoffMs + " ms");
            s.outcomes.add(new Outcome(j.seq, null, reason(e), clock.nowMs() - startMs));
        }
    }

    /** Worker thread: hands finished transcriptions to the machine, in arrival order. */
    private boolean applyOutcomes(Session s) {
        boolean any = false;
        for (Outcome o; (o = s.outcomes.poll()) != null; ) {
            any = true;
            if (o.seq == SEARCHING) {
                s.serverNote = o.error;
                publishStatus(s);
                continue;
            }
            if (o.seq == FIND_SERVER) {
                s.serverNote = null;
                s.serverProblem = o.error;
                publishStatus(s);
                continue;
            }
            long now = clock.nowMs();
            UtteranceLog log = s.logs.get(o.seq);
            if (log != null) {
                log.answered = true;
                log.latencyMs = o.latencyMs;
            }
            if (o.result != null) {
                s.serverProblem = null;
                s.serverTooOld = !o.result.hasConfidence();
                publishStatus(s);
                // Debug builds only: the words of command-length phrases, to tune the keywords.
                // Dictated messages are never logged.
                if (logShortPhraseText && log != null
                        && log.speechMs <= SafetyGates.MAX_COMMAND_SPEECH_MS) {
                    LimeLog.info("Voice typing short phrase: \"" + o.result.text + "\" noSpeech="
                            + o.result.noSpeechProb + " logprob=" + o.result.avgLogprob
                            + " compression=" + o.result.compressionRatio);
                }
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
        } else {
            if (s.messageOpen) {
                status = VoiceTypingState.Status.MESSAGE_OPEN;
            } else if (s.serverTooOld) {
                status = VoiceTypingState.Status.SERVER_TOO_OLD;
            } else {
                status = VoiceTypingState.Status.LISTENING;
            }
            detail = s.serverNote;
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
            if (s.findServer && (s.retryAtMs == Long.MIN_VALUE || clock.nowMs() >= s.retryAtMs)) {
                findServer(s);
                work = true;
            }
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
        if (s.audioDropped.getAndSet(false)) s.machine.onAudioLost(clock.nowMs());
        s.machine.tick(clock.nowMs());
    }

    /** Test hook: one pass of the worker thread's loop, without the transcription thread. */
    void workerPassForTest() {
        Session s = session;
        if (s != null) workerPass(s, s.chunks.poll());
    }

    int queuedChunksForTest() {
        Session s = session;
        return s == null ? 0 : s.chunks.size();
    }

    short[] oldestQueuedChunkForTest() {
        return session.chunks.peek().pcm48k;
    }
}
