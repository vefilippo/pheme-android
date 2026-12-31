package com.limelight.binding.input;

/** The controller that opened the menu over the game. */
public interface GameInputDevice {
    /** It moves the PC's mouse instead of playing. */
    boolean isMouseOn();

    void toggleMouse();
}
