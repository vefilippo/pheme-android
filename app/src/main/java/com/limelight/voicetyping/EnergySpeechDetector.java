package com.limelight.voicetyping;

/**
 * RMS-based speech detector: the fallback when ONNX Runtime can't load, and the detector used in
 * tests. Stateless.
 */
public final class EnergySpeechDetector implements SpeechDetector {
    /** RMS at or below which a frame is considered silence. */
    static final float QUIET_RMS = 250f;
    /** RMS at or above which a frame is considered speech. */
    static final float LOUD_RMS = 500f;
    static final float QUIET_PROBABILITY = 0.1f;
    static final float LOUD_PROBABILITY = 0.9f;

    @Override
    public float probability(short[] frame16k) {
        double sumSquares = 0;
        for (short s : frame16k) {
            sumSquares += (double) s * s;
        }
        float rms = frame16k.length == 0 ? 0f : (float) Math.sqrt(sumSquares / frame16k.length);
        if (rms <= QUIET_RMS) {
            return QUIET_PROBABILITY;
        }
        if (rms >= LOUD_RMS) {
            return LOUD_PROBABILITY;
        }
        float t = (rms - QUIET_RMS) / (LOUD_RMS - QUIET_RMS);
        return QUIET_PROBABILITY + t * (LOUD_PROBABILITY - QUIET_PROBABILITY);
    }

    @Override
    public void reset() {
    }
}
