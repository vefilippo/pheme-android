package com.limelight.voicetyping;

/** Checks an utterance must pass before it is trusted as a command (and confidence for dictation). */
public final class SafetyGates {
    public static final int MIN_COMMAND_SPEECH_MS = 250;
    public static final int MAX_COMMAND_SPEECH_MS = 1500;
    public static final float MAX_NO_SPEECH_PROB = 0.5f;
    public static final float MIN_AVG_LOGPROB = -0.8f;
    public static final float MAX_COMPRESSION_RATIO = 2.4f;
    /** Minimum 16-bit RMS of command speech; starting value, tuned on the device. */
    public static final int MIN_COMMAND_RMS = 600;

    private SafetyGates() {}

    /**
     * True when every confidence value the server returned is within its gate. Missing values
     * (old server) are skipped, so a result without confidence passes. A NaN value fails its
     * gate: the comparisons are written so that anything not provably within range fails.
     */
    public static boolean passesConfidence(TranscriptionResult r) {
        if (!r.hasConfidence()) return true;
        if (r.noSpeechProb != null && !(r.noSpeechProb <= MAX_NO_SPEECH_PROB)) return false;
        if (r.avgLogprob != null && !(r.avgLogprob >= MIN_AVG_LOGPROB)) return false;
        return r.compressionRatio == null || r.compressionRatio <= MAX_COMPRESSION_RATIO;
    }

    /** True when the speech length is in the command range and it is loud enough. */
    public static boolean isCommandShaped(int speechMs, double rms) {
        return speechMs >= MIN_COMMAND_SPEECH_MS && speechMs <= MAX_COMMAND_SPEECH_MS
                && rms >= MIN_COMMAND_RMS;
    }
}
