package com.limelight.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SliderStepsTest {
    private final SliderSteps bitrate = new SliderSteps(500, 300000, 500, 1000);
    private final SliderSteps deadzone = new SliderSteps(-20, 20, 1, 0);

    @Test
    public void press_movesByOneStep() {
        assertEquals(21000, bitrate.press(20000, true, 0));
        assertEquals(19000, bitrate.press(20000, false, 0));
        assertEquals(-1, deadzone.press(0, false, 0));
        assertEquals(new SliderSteps(-200, 200, 10, 0).press(-10, true, 0), 0);
    }

    @Test
    public void press_stopsAtTheEnds() {
        assertEquals(500, bitrate.press(1000, false, 0));
        assertEquals(500, bitrate.press(500, false, 0));
        assertEquals(300000, bitrate.press(299500, true, 0));
        assertEquals(300000, bitrate.press(300000, true, 0));
    }

    @Test
    public void betweenTwoSteps_goesBackOnAStep_theRightWay() {
        assertEquals(11000, bitrate.press(10300, true, 0));
        assertEquals(9500, bitrate.press(10300, false, 0));
        SliderSteps tens = new SliderSteps(-200, 200, 10, 0);
        assertEquals(20, tens.press(15, true, 0));
        assertEquals(10, tens.press(15, false, 0));
        assertEquals(-10, tens.press(-15, true, 0));
        assertEquals(-20, tens.press(-15, false, 0));
    }

    @Test
    public void outsideTheRange_onlyTheWayBackDoesSomething() {
        assertEquals(400000, bitrate.press(400000, true, 0));
        assertEquals(300000, bitrate.press(400000, false, 0));
        assertEquals(0, bitrate.press(0, false, 0));
        assertEquals(1000, bitrate.press(0, true, 0));
    }

    @Test
    public void held_isFastEnoughForTheWholeRange_andStaysOnSteps() {
        int value = 500, presses = 0;
        while (value < 300000) {
            int next = bitrate.press(value, true, presses++);
            assertTrue(next > value);
            assertEquals(0, next % 500);
            value = next;
        }
        assertTrue("" + presses, presses < 100);
    }

    @Test
    public void drag_roundsToASteps() {
        assertEquals(500, bitrate.drag(0));
        assertEquals(1000, bitrate.drag(400));
        assertEquals(300000, bitrate.drag(299500));
        assertEquals(-20, deadzone.drag(0));
        assertEquals(20, deadzone.drag(40));
    }
}
