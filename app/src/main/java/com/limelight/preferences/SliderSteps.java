package com.limelight.preferences;

/** How the value of a slider moves. A stored value outside the range or between two steps stays as it is until it is moved. */
final class SliderSteps {
    /** After this many repeats of a held arrow it goes faster, so the far end is never minutes away. */
    private static final int SLOW_REPEATS = 10;
    private static final int FAST_STEPS = 60;

    final int min, max;
    private final int step, keyStep;

    /** @param keyStep the step of one press of an arrow, or 0 for the same as step */
    SliderSteps(int min, int max, int step, int keyStep) {
        this.min = min;
        this.max = max;
        this.step = Math.max(1, step);
        this.keyStep = keyStep > 0 ? keyStep : this.step;
    }

    /** The value after an arrow. The same value if there is nothing further that way. */
    int press(int value, boolean up, int repeat) {
        if (up ? value >= max : value <= min) {
            return value;
        }
        int by = keyStep;
        if (repeat >= SLOW_REPEATS) {
            by *= Math.max(1, (max - min) / FAST_STEPS / keyStep);
        }
        // Back on a whole step, but never past the one it was heading for
        int next = up ? Math.floorDiv(value + by, step) * step : -Math.floorDiv(-(value - by), step) * step;
        return within(next);
    }

    /** The value for a place on the bar. */
    int drag(int position) {
        return within(Math.round((float) (min + position) / step) * step);
    }

    int within(int value) {
        return Math.max(min, Math.min(max, value));
    }
}
