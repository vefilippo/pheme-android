package com.limelight.voicetyping;

import android.content.Context;

/**
 * Picks the {@link SpeechDetector} voice typing uses. Only {@link EnergySpeechDetector} for now:
 * Silero VAD missed the CPU budget on the Chromecast with Google TV (see
 * docs/investigations/2026-11-10-silero-vad-on-dongle.md).
 */
public final class SpeechDetectors {
    private SpeechDetectors() {
    }

    /** Returns a new detector; {@code c} is for detectors that load assets. */
    public static SpeechDetector create(Context c) {
        return new EnergySpeechDetector();
    }
}
