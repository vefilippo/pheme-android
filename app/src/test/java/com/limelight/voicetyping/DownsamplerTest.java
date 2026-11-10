package com.limelight.voicetyping;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class DownsamplerTest {
    @Test public void averagesEachGroupOfThree() {
        assertArrayEquals(new short[] {3, 6},
                new Downsampler().push(new short[] {3, 3, 3, 6, 6, 6}, 6));
    }

    @Test public void carriesLeftoversBetweenCalls() {
        Downsampler d = new Downsampler();
        short[] first = d.push(new short[] {3, 3, 3, 6}, 4);
        short[] second = d.push(new short[] {6, 6}, 2);
        assertArrayEquals(new short[] {3}, first);
        assertArrayEquals(new short[] {6}, second);
    }

    @Test public void singleSamplePushesCarryPartialGroups() {
        Downsampler d = new Downsampler();
        assertArrayEquals(new short[0], d.push(new short[] {1}, 1));
        assertArrayEquals(new short[0], d.push(new short[] {2}, 1));
        assertArrayEquals(new short[] {2}, d.push(new short[] {3, 7}, 2));
        assertArrayEquals(new short[] {7}, d.push(new short[] {7, 7}, 2));
    }

    @Test public void usesOnlyCountSamples() {
        assertArrayEquals(new short[] {1},
                new Downsampler().push(new short[] {0, 1, 2, 9, 9, 9}, 3));
    }

    @Test public void averagesNegativeAndExtremeValues() {
        assertArrayEquals(new short[] {-2, Short.MAX_VALUE, Short.MIN_VALUE},
                new Downsampler().push(new short[] {-3, -2, -1,
                        Short.MAX_VALUE, Short.MAX_VALUE, Short.MAX_VALUE,
                        Short.MIN_VALUE, Short.MIN_VALUE, Short.MIN_VALUE}, 9));
    }
}
