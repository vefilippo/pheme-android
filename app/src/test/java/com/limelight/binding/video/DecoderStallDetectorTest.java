package com.limelight.binding.video;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The Chromecast with Google TV's Amlogic HEVC decoder can get stuck on a corrupted reference
 * picture: it keeps accepting input but produces no output (green, frozen picture) until the
 * host sends a new IDR frame. The detector spots "input flowing, no output" so the renderer can
 * ask for that IDR frame by itself.
 */
public class DecoderStallDetectorTest {
    private static final long MS = 1_000_000L;

    /** Feeds one input frame every 16 ms from startMs to endMs (exclusive). */
    private static long feedInputs(DecoderStallDetector d, long startMs, long endMs) {
        long t = startMs;
        for (; t < endMs; t += 16) {
            d.onInputQueued(t * MS);
        }
        return t;
    }

    @Test
    public void healthyStreamNeverRequestsIdr() {
        DecoderStallDetector d = new DecoderStallDetector();
        for (long t = 0; t < 5000; t += 16) {
            d.onInputQueued(t * MS);
            d.onOutput((t + 5) * MS);
            assertFalse("no stall at " + t + " ms", d.shouldRequestIdr((t + 6) * MS));
        }
    }

    @Test
    public void inputWithoutOutputRequestsIdrAfterThreshold() {
        DecoderStallDetector d = new DecoderStallDetector();
        d.onInputQueued(0);
        d.onOutput(5 * MS);

        feedInputs(d, 16, 16 + DecoderStallDetector.STALL_MS - 50);
        assertFalse("too early", d.shouldRequestIdr((5 + DecoderStallDetector.STALL_MS - 50) * MS));

        long now = feedInputs(d, 16 + DecoderStallDetector.STALL_MS - 50, 16 + DecoderStallDetector.STALL_MS + 50);
        assertTrue("stalled decoder must ask for an IDR frame", d.shouldRequestIdr(now * MS));
    }

    @Test
    public void noRequestBeforeFirstOutput() {
        // Decoder start-up: the stream already begins with an IDR frame, so don't add another.
        DecoderStallDetector d = new DecoderStallDetector();
        long now = feedInputs(d, 0, 3000);
        assertFalse(d.shouldRequestIdr(now * MS));
    }

    @Test
    public void noRequestWhenHostSendsNothing() {
        // A static desktop can make the host stop sending frames: no input means no stall.
        DecoderStallDetector d = new DecoderStallDetector();
        d.onInputQueued(0);
        d.onOutput(5 * MS);
        assertFalse(d.shouldRequestIdr(5000 * MS));
    }

    @Test
    public void requestIsNotRepeatedUntilCooldownAndNewInput() {
        DecoderStallDetector d = new DecoderStallDetector();
        d.onInputQueued(0);
        d.onOutput(5 * MS);
        long now = feedInputs(d, 16, 16 + DecoderStallDetector.STALL_MS + 50);
        assertTrue(d.shouldRequestIdr(now * MS));
        assertFalse("one request per stall check", d.shouldRequestIdr(now * MS));

        // Still stuck after the IDR frame: ask again, but only after the cooldown.
        long later = feedInputs(d, now, now + DecoderStallDetector.COOLDOWN_MS - 100);
        assertFalse("within cooldown", d.shouldRequestIdr(later * MS));
        later = feedInputs(d, later, now + DecoderStallDetector.COOLDOWN_MS + 50);
        assertTrue("still stalled after cooldown", d.shouldRequestIdr(later * MS));
    }

    @Test
    public void outputAfterRequestClearsTheStall() {
        DecoderStallDetector d = new DecoderStallDetector();
        d.onInputQueued(0);
        d.onOutput(5 * MS);
        long now = feedInputs(d, 16, 16 + DecoderStallDetector.STALL_MS + 50);
        assertTrue(d.shouldRequestIdr(now * MS));

        // The IDR frame repaired the decoder: frames come out again.
        for (long t = now; t < now + 3000; t += 16) {
            d.onInputQueued(t * MS);
            d.onOutput((t + 5) * MS);
            assertFalse(d.shouldRequestIdr((t + 6) * MS));
        }
    }
}
