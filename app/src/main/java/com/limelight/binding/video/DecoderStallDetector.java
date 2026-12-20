package com.limelight.binding.video;

/**
 * Spots a hardware decoder that keeps accepting input but stops producing output.
 *
 * The Chromecast with Google TV's Amlogic HEVC decoder can get stuck on a corrupted reference
 * picture without any network loss: every following frame is discarded and the screen stays
 * green and frozen until the host sends a new IDR frame. That state is visible from the app as
 * "input keeps being queued, nothing comes out", so the renderer can ask for an IDR frame itself
 * (the same thing the "Refresh video" menu entry does) instead of waiting for the user.
 *
 * Only input with no output counts: a host that stops sending frames (static desktop) is not a
 * stall. Nothing is checked before the first output frame, since every stream starts with an IDR.
 * Thread-safe: input is reported by the submit thread, output by the renderer thread.
 */
public class DecoderStallDetector {
    /** How long input may flow without any output before we ask for an IDR frame. */
    static final long STALL_MS = 500;
    /** Minimum time between two IDR requests while the decoder stays stuck. */
    static final long COOLDOWN_MS = 1000;
    /** Input frames that must arrive without output, so a lone late frame is not a stall. */
    static final int MIN_INPUTS = 10;

    private static final long STALL_NS = STALL_MS * 1_000_000L;
    private static final long COOLDOWN_NS = COOLDOWN_MS * 1_000_000L;

    private boolean hadOutput;
    private long lastOutputNs;
    private long lastRequestNs;
    private boolean requested;
    private int inputsSinceOutput;

    public synchronized void onInputQueued(long nowNs) {
        inputsSinceOutput++;
    }

    public synchronized void onOutput(long nowNs) {
        hadOutput = true;
        lastOutputNs = nowNs;
        inputsSinceOutput = 0;
        requested = false;
    }

    /** Returns true once per stall (and again after the cooldown if it persists). */
    public synchronized boolean shouldRequestIdr(long nowNs) {
        if (!hadOutput || inputsSinceOutput < MIN_INPUTS) {
            return false;
        }
        if (nowNs - lastOutputNs < STALL_NS) {
            return false;
        }
        if (requested && nowNs - lastRequestNs < COOLDOWN_NS) {
            return false;
        }
        requested = true;
        lastRequestNs = nowNs;
        inputsSinceOutput = 0;
        return true;
    }
}
