package com.limelight.voicetyping;

/** One phrase cut from the microphone audio by the {@link Segmenter}. */
public final class Utterance {
    /** 16 kHz mono audio: pre-roll, speech and post-pad. */
    public final short[] pcm16k;
    /** From speech start to the last speech frame, in whole frames. */
    public final int speechMs;
    /** RMS of the speech frames, 16-bit scale. */
    public final double rms;
    /** Clock time of the audio push that ended the utterance. */
    public final long endedAtMs;

    public Utterance(short[] pcm16k, int speechMs, double rms, long endedAtMs) {
        this.pcm16k = pcm16k;
        this.speechMs = speechMs;
        this.rms = rms;
        this.endedAtMs = endedAtMs;
    }
}
