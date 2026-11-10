package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class EnergySpeechDetectorTest {
    private static short[] square(int amplitude) {
        short[] frame = new short[SpeechDetector.FRAME];
        for (int i = 0; i < frame.length; i++) {
            frame[i] = (short) (i % 2 == 0 ? amplitude : -amplitude);
        }
        return frame;
    }

    @Test public void silentFrameIsNotSpeech() {
        assertTrue(new EnergySpeechDetector().probability(new short[SpeechDetector.FRAME]) < 0.35f);
    }

    @Test public void loudFrameIsSpeech() {
        assertTrue(new EnergySpeechDetector().probability(square(3000)) > 0.5f);
    }

    @Test public void clampsAtBothEnds() {
        EnergySpeechDetector d = new EnergySpeechDetector();
        assertEquals(0.1f, d.probability(square(100)), 1e-6f);
        assertEquals(0.9f, d.probability(square(20000)), 1e-6f);
    }

    @Test public void isLinearBetweenThresholds() {
        assertEquals(0.5f, new EnergySpeechDetector().probability(square(375)), 1e-4f);
    }
}
