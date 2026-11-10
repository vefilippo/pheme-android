package com.limelight.voicetyping;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HallucinationFilterTest {
    @Test public void knownHallucinationsAreFiltered() {
        String[] texts = {"Grazie.", "grazie a tutti", "Grazie per la visione!",
                "Sottotitoli a cura di QTSS", "Thank you.", "Thanks for watching!",
                "you", "Bye.", "...", "", "   "};
        for (String t : texts) {
            assertTrue("expected hallucination: \"" + t + "\"", HallucinationFilter.isHallucination(t));
        }
    }

    @Test public void nullIsFiltered() {
        assertTrue(HallucinationFilter.isHallucination(null));
    }

    @Test public void realSpeechContainingThanksIsKept() {
        assertFalse(HallucinationFilter.isHallucination("grazie mille ragazzi, bel raid"));
        assertFalse(HallucinationFilter.isHallucination("thank you for the carry"));
    }
}
