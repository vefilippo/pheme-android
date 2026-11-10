package com.limelight.voicetyping;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * Decides what each transcribed utterance does to the message: open, dictate, undo, discard,
 * or send after a countdown. The one place that calls {@link Output#send}, so every rule here
 * leans towards not sending: an untrusted, stale, out-of-order or interrupted send never sends.
 *
 * <p>Not thread-safe by design: the engine calls it from one thread. Results are buffered and
 * applied strictly in utterance order.
 */
public final class DictationMachine {
    /** Receives overlay updates and the text to type. Called synchronously on the caller's thread. */
    public interface Output {
        /**
         * A brief notice ({@link OverlayState.Mode#SENT} etc.) is always followed straight away by
         * the lasting state that applies next; the overlay keeps the notice up for a moment first.
         */
        void showOverlay(OverlayState s);

        void send(String text);
    }

    /** What applying one utterance did; for the tuning log. */
    public enum Applied { OPEN, DICTATION, COUNTDOWN, REPEAT, CANCEL, UNDO, DROPPED, IGNORED, IGNORED_IDLE }

    /** Told after each utterance is applied, in utterance order. */
    public interface AppliedListener {
        /** {@code trusted}: it passed the command checks (false when it had no usable result). */
        void onApplied(long seq, Applied what, boolean trusted);
    }

    public static final long COUNTDOWN_MS = 2000;
    public static final long SILENCE_DISCARD_MS = 30_000;
    public static final long STALE_RESULT_MS = 10_000;
    public static final int IDLE_MAX_SPEECH_MS = 1500;

    private enum Phase { IDLE, OPEN, COUNTDOWN }

    /** A queued utterance waiting for its turn. */
    private static final class Pending {
        final long endedAtMs;
        final int speechMs;
        final double rms;
        /** Spoken while a send was counting down or being stopped: its send is untrusted. */
        boolean ignoreSend;
        /** An earlier utterance was dropped after this one was queued: its send is untrusted. */
        boolean earlierDropped;
        boolean resolved;
        /** Set when applied: it passed the command checks. */
        boolean trusted;
        long arrivedAtMs;
        /** Null once resolved means the transcription failed or timed out. */
        TranscriptionResult result;

        Pending(long endedAtMs, int speechMs, double rms, boolean ignoreSend) {
            this.endedAtMs = endedAtMs;
            this.speechMs = speechMs;
            this.rms = rms;
            this.ignoreSend = ignoreSend;
        }
    }

    private final Output out;
    private AppliedListener appliedListener;

    private Phase phase = Phase.IDLE;
    private String language;
    private final List<String> phrases = new ArrayList<>();
    private long countdownStartMs;
    private int countdownSeconds;
    /** Last open, utterance end or speech start while a message is open. */
    private long lastActivityMs;

    private final TreeMap<Long, Pending> pending = new TreeMap<>();
    private long nextSeq = 1;
    private long nextToApply = 1;
    private long lastQueuedEndMs = Long.MIN_VALUE;
    private long lastLoudSpeechStartMs = Long.MIN_VALUE;
    /** A send was stopped while its interrupting speech was still in progress: tag the next one. */
    private boolean ignoreSendOnNextQueued;

    /** What the overlay shows now; it starts out showing idle. */
    private OverlayState lastShown = idleState();

    public DictationMachine(Output out) {
        this.out = out;
    }

    public void setAppliedListener(AppliedListener l) {
        appliedListener = l;
    }

    /** Whether an utterance of this speech length should go to the server at all. */
    public boolean shouldTranscribe(int speechMs) {
        return phase != Phase.IDLE || speechMs <= IDLE_MAX_SPEECH_MS;
    }

    /** The open message's language, or null when idle (the server detects it). */
    public String forcedLanguage() {
        return phase == Phase.IDLE ? null : language;
    }

    /** A VAD speech start. Loud speech during the countdown stops the send. */
    public void onSpeechStart(long nowMs, boolean loud) {
        if (phase == Phase.IDLE) return;
        lastActivityMs = nowMs;
        if (!loud) return;
        lastLoudSpeechStartMs = nowMs;
        if (phase == Phase.COUNTDOWN) {
            ignoreSendOnNextQueued = true;
            phase = Phase.OPEN;
            showLasting();
        }
    }

    /**
     * Audio was lost before the speech detector saw it (the capture queue overflowed). It may have
     * held speech, so a running countdown stops as if loud speech had started.
     */
    public void onAudioLost(long nowMs) {
        if (phase == Phase.COUNTDOWN) onSpeechStart(nowMs, true);
    }

    /**
     * Registers an utterance sent for transcription; returns its sequence id. An utterance that
     * ends during the countdown stops it, however quietly it started: whatever it turns out to
     * say, the user spoke.
     */
    public long onUtteranceQueued(long endedAtMs, int speechMs, double rms) {
        long seq = nextSeq++;
        boolean ignoreSend = phase == Phase.COUNTDOWN || ignoreSendOnNextQueued;
        ignoreSendOnNextQueued = false;
        if (phase == Phase.COUNTDOWN) phase = Phase.OPEN;
        pending.put(seq, new Pending(endedAtMs, speechMs, rms, ignoreSend));
        lastQueuedEndMs = endedAtMs;
        if (phase != Phase.IDLE) {
            lastActivityMs = endedAtMs;
            showLasting();
        }
        return seq;
    }

    public void onResult(long seqId, long nowMs, TranscriptionResult r) {
        resolve(seqId, nowMs, r);
    }

    public void onFailure(long seqId, long nowMs) {
        resolve(seqId, nowMs, null);
    }

    /** Drives the countdown, the silence discard and the timeout of lost results. */
    public void tick(long nowMs) {
        Pending head = pending.get(nextToApply);
        if (head != null && !head.resolved && nowMs - head.endedAtMs > STALE_RESULT_MS) {
            resolve(nextToApply, nowMs, null);
        }
        if (phase == Phase.COUNTDOWN) {
            long left = COUNTDOWN_MS - (nowMs - countdownStartMs);
            if (left <= 0) {
                String text = messageText();
                String lang = language;
                closeMessage();
                out.send(text);
                notice(OverlayState.Mode.SENT, lang, text);
            } else {
                countdownSeconds = secondsLeft(left);
                showLasting();
            }
        } else if (phase == Phase.OPEN && nowMs - lastActivityMs >= SILENCE_DISCARD_MS) {
            discard(OverlayState.Mode.CANCELLED_SILENCE);
        }
    }

    /** Back to idle without sending (stream end, disable). Results still in flight are ignored. */
    public void reset() {
        closeMessage();
        pending.clear();
        nextToApply = nextSeq;
        ignoreSendOnNextQueued = false;
        showLasting();
    }

    private void resolve(long seqId, long nowMs, TranscriptionResult r) {
        Pending p = pending.get(seqId);
        if (p == null || p.resolved) return;
        p.resolved = true;
        p.arrivedAtMs = nowMs;
        p.result = r;
        while (true) {
            Pending head = pending.get(nextToApply);
            if (head == null || !head.resolved) break;
            pending.remove(nextToApply);
            long seq = nextToApply++;
            Applied what = apply(seq, head, nowMs);
            showLasting();
            AppliedListener l = appliedListener;
            if (l != null) l.onApplied(seq, what, head.trusted);
        }
        showLasting();
    }

    private Applied apply(long seq, Pending p, long nowMs) {
        TranscriptionResult r = p.result;
        if (r == null || HallucinationFilter.isHallucination(r.text)) {
            return dropped();
        }
        Keywords.Command cmd = Keywords.classify(r.text);
        // A stale send is answered with "repeat" (in applySend); anything else stale is dropped.
        if (cmd != Keywords.Command.SEND && p.arrivedAtMs - p.endedAtMs > STALE_RESULT_MS) {
            return dropped();
        }
        boolean trusted = SafetyGates.isCommandShaped(p.speechMs, p.rms)
                && SafetyGates.passesConfidence(r);
        p.trusted = trusted;

        if (phase == Phase.IDLE) {
            if (trusted && (cmd == Keywords.Command.OPEN_IT || cmd == Keywords.Command.OPEN_EN)) {
                phase = Phase.OPEN;
                language = cmd == Keywords.Command.OPEN_IT ? "it" : "en";
                phrases.clear();
                lastActivityMs = nowMs;
                return Applied.OPEN;
            }
            return Applied.IGNORED_IDLE;
        }

        switch (cmd) {
            case OPEN_IT:
            case OPEN_EN:
                return Applied.IGNORED; // a message is already open; keywords are never typed
            case SEND:
                return applySend(seq, p, trusted, nowMs);
            case CANCEL:
                // Cancelling can only lose a message, never send one: a command-shaped "annulla"
                // counts even when Whisper is unsure of its spelling ("Anula.").
                if (!SafetyGates.isCommandShaped(p.speechMs, p.rms)) return dropped();
                discard(OverlayState.Mode.CANCELLED);
                return Applied.CANCEL;
            case UNDO:
                if (!trusted) return dropped();
                phase = Phase.OPEN;
                if (!phrases.isEmpty()) phrases.remove(phrases.size() - 1);
                return Applied.UNDO;
            default:
                if (!SafetyGates.passesConfidence(r)) return dropped();
                String text = r.text.trim();
                phase = Phase.OPEN; // the message changed: never send it on an old countdown
                phrases.add(text);
                return Applied.DICTATION;
        }
    }

    private Applied applySend(long seq, Pending p, boolean trusted, long nowMs) {
        if (phase == Phase.COUNTDOWN) return Applied.IGNORED;
        if (phrases.isEmpty()) {
            notice(OverlayState.Mode.NOTHING_TO_SEND, language, "");
            return Applied.IGNORED;
        }
        if (!trusted || p.ignoreSend || p.earlierDropped
                || nowMs - p.endedAtMs > STALE_RESULT_MS) {
            notice(OverlayState.Mode.REPEAT_SEND, language, messageText());
            return Applied.REPEAT;
        }
        if (lastLoudSpeechStartMs > p.endedAtMs || lastQueuedEndMs > p.endedAtMs) {
            // The user kept talking after the send keyword (loudly, or in a later utterance,
            // however quiet): treat it as a stopped countdown.
            for (Pending later : pending.tailMap(seq, false).values()) later.ignoreSend = true;
            if (lastLoudSpeechStartMs > lastQueuedEndMs) ignoreSendOnNextQueued = true;
            return Applied.IGNORED;
        }
        phase = Phase.COUNTDOWN;
        countdownStartMs = nowMs;
        countdownSeconds = secondsLeft(COUNTDOWN_MS);
        return Applied.COUNTDOWN;
    }

    private void discard(OverlayState.Mode why) {
        String lang = language;
        String text = messageText();
        closeMessage();
        notice(why, lang, text);
    }

    /**
     * An utterance of the open message was lost (failed, timed out, stale, hallucinated or
     * untrusted). Send keywords already queued behind it are no longer trusted: the message
     * they would send is not what the user heard themselves say.
     */
    private Applied dropped() {
        if (phase == Phase.IDLE) return Applied.DROPPED;
        for (Pending later : pending.values()) later.earlierDropped = true;
        if (phase == Phase.OPEN) notice(OverlayState.Mode.UNCLEAR, language, messageText());
        return Applied.DROPPED;
    }

    private void closeMessage() {
        phase = Phase.IDLE;
        language = null;
        phrases.clear();
    }

    private String messageText() {
        StringBuilder sb = new StringBuilder();
        for (String p : phrases) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(p);
        }
        // "slash" and "p" often arrive as two phrases, so the whole message is rewritten
        return SlashCommands.rewrite(sb.toString());
    }

    private boolean anyUnresolved() {
        for (Pending p : pending.values()) {
            if (!p.resolved) return true;
        }
        return false;
    }

    private static OverlayState idleState() {
        return new OverlayState(OverlayState.Mode.IDLE, null, "", 0);
    }

    private void notice(OverlayState.Mode mode, String lang, String text) {
        out.showOverlay(new OverlayState(mode, lang, text, 0));
        lastShown = null;
        showLasting();
    }

    /** Shows the lasting state if it differs from what was last shown. */
    private void showLasting() {
        OverlayState s;
        switch (phase) {
            case IDLE:
                s = idleState();
                break;
            case COUNTDOWN:
                s = new OverlayState(OverlayState.Mode.COUNTDOWN, language, messageText(),
                        countdownSeconds);
                break;
            default:
                s = new OverlayState(anyUnresolved() ? OverlayState.Mode.TRANSCRIBING
                        : OverlayState.Mode.OPEN, language, messageText(), 0);
        }
        if (s.sameAs(lastShown)) return;
        lastShown = s;
        out.showOverlay(s);
    }

    private static int secondsLeft(long msLeft) {
        return (int) ((msLeft + 999) / 1000);
    }
}
