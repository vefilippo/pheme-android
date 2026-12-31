package com.limelight.streammenu;

import android.view.KeyEvent;

import com.limelight.binding.input.ControllerHandler;

/** Start pressed, then pressed again and held: what opens the menu during the game also closes it. */
final class StartGesture {
    private long downTime;
    private long upTime = Long.MIN_VALUE / 2;
    private boolean second;

    /** True when the button comes up and the gesture is complete. */
    boolean onKey(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                downTime = event.getEventTime();
                second = downTime - upTime <= ControllerHandler.QUICK_MENU_FIRST_STAGE_MS;
            }
            return false;
        }
        upTime = event.getEventTime();
        boolean complete = second && upTime - downTime > ControllerHandler.START_DOWN_TIME_MOUSE_MODE_MS;
        second = false;
        return complete;
    }
}
