package com.limelight.voicetyping;

/** Voice activity detector working on fixed-size 16 kHz frames. */
public interface SpeechDetector {
    /** Samples per frame (32 ms at 16 kHz). */
    int FRAME = 512;

    /** Probability in [0, 1] that the frame of {@link #FRAME} samples contains speech. */
    float probability(short[] frame16k);

    /** Clears any state carried between frames. */
    void reset();
}
