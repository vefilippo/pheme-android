package com.limelight.voicetyping;

import android.content.Context;

import com.limelight.LimeLog;

/** Picks the {@link SpeechDetector} voice typing uses. */
public final class SpeechDetectors {
    /**
     * Whether to try Silero VAD first. Off: on the Chromecast with Google TV (armeabi-v7a,
     * Cortex-A55) Silero averaged 4.7 ms per 32 ms frame, over the 3 ms budget.
     */
    static final boolean SILERO_ENABLED = false;

    private SpeechDetectors() {
    }

    /**
     * {@link EnergySpeechDetector} unless {@link #SILERO_ENABLED}; then Silero VAD when ONNX
     * Runtime and the model load, falling back to energy otherwise.
     */
    public static SpeechDetector create(Context c) {
        if (!SILERO_ENABLED) {
            return new EnergySpeechDetector();
        }
        try {
            return new SileroSpeechDetector(c);
        } catch (Throwable t) {
            // UnsatisfiedLinkError, OrtException, IOException...: voice typing still works on energy.
            LimeLog.warning("Silero VAD unavailable, using energy detector: " + t.getClass().getSimpleName());
            return new EnergySpeechDetector();
        }
    }
}
