package com.limelight.voicetyping;

/**
 * Converts 48 kHz mono PCM to 16 kHz by averaging each group of three samples. Samples that don't
 * complete a group are carried over to the next call. Not thread-safe.
 */
public final class Downsampler {
    private static final int RATIO = 3;

    /** Sum and count of the samples of the group still being filled. */
    private int pendingSum;
    private int pendingCount;

    /** Returns the 16 kHz samples for the first {@code count} samples of {@code in48k}. */
    public short[] push(short[] in48k, int count) {
        short[] out = new short[(pendingCount + count) / RATIO];
        int o = 0;
        for (int i = 0; i < count; i++) {
            pendingSum += in48k[i];
            if (++pendingCount == RATIO) {
                out[o++] = (short) Math.round(pendingSum / (float) RATIO);
                pendingSum = 0;
                pendingCount = 0;
            }
        }
        return out;
    }
}
