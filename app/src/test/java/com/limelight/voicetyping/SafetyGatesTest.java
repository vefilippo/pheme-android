package com.limelight.voicetyping;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SafetyGatesTest {
    private static TranscriptionResult result(Float noSpeech, Float logprob, Float compression) {
        return new TranscriptionResult("invia", "it", noSpeech, logprob, compression);
    }

    @Test public void noSpeechProbGate() {
        assertFalse(SafetyGates.passesConfidence(result(0.6f, -0.2f, 1.0f)));
        assertTrue(SafetyGates.passesConfidence(result(0.5f, -0.2f, 1.0f)));
    }

    @Test public void avgLogprobGate() {
        assertFalse(SafetyGates.passesConfidence(result(0.1f, -0.9f, 1.0f)));
        assertTrue(SafetyGates.passesConfidence(result(0.1f, -0.8f, 1.0f)));
    }

    @Test public void compressionRatioGate() {
        assertFalse(SafetyGates.passesConfidence(result(0.1f, -0.2f, 2.5f)));
        assertTrue(SafetyGates.passesConfidence(result(0.1f, -0.2f, 2.4f)));
    }

    @Test public void missingConfidencePassesWhenServerIsOld() {
        TranscriptionResult old = result(null, null, null);
        assertFalse(old.hasConfidence());
        assertTrue(SafetyGates.passesConfidence(old));
    }

    @Test public void commandShapeNeedsLengthAndLoudness() {
        assertFalse(SafetyGates.isCommandShaped(249, 1000));
        assertTrue(SafetyGates.isCommandShaped(250, 1000));
        assertTrue(SafetyGates.isCommandShaped(1500, 1000));
        assertFalse(SafetyGates.isCommandShaped(1501, 1000));
        assertFalse(SafetyGates.isCommandShaped(800, 599));
    }
}
