package com.limelight.streammenu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What the menu needs to know about the stream, read again each time it is drawn. */
public final class StreamMenuState {
    /** Null when unknown. */
    public String gameName, pcName;
    /** The stream is running: before that there is no picture to fix. */
    public boolean connected;

    public boolean headsetConnected, soundOnTv;
    /** The app itself plays to the headset, so it has a volume to set. */
    public boolean drivingHeadset;
    public int headsetPercent;

    public boolean statsOn, zoomOn, voiceTypingOn;
    /** Where the voice badge is, in words. */
    public String voiceCorner;

    /** False for the input-only app. */
    public boolean mouseModeAllowed;
    /** The stream is on another display than the menu. */
    public boolean externalDisplay;
    public boolean tv, touch;

    public boolean openedByController;
    /** That controller moves the mouse. */
    public boolean controllerMouseOn;

    public List<String> pcCommands = new ArrayList<>();

    private Object[] fields() {
        return new Object[]{gameName, pcName, connected, headsetConnected, soundOnTv, drivingHeadset, headsetPercent, statsOn, zoomOn,
                voiceTypingOn, voiceCorner, mouseModeAllowed, externalDisplay, tv, touch, openedByController, controllerMouseOn, pcCommands};
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof StreamMenuState && Arrays.equals(fields(), ((StreamMenuState) other).fields());
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(fields());
    }
}
