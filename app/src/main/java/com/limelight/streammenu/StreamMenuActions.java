package com.limelight.streammenu;

import java.util.List;

/** What the menu asks of the stream. Except where noted, the menu is already closed when these run. */
public interface StreamMenuActions {
    StreamMenuState state();

    /** Sound or Stats. The menu stays open. */
    void toggle(StreamMenuModel.Id id);

    /** An action without a list or a question. */
    void run(StreamMenuModel.Id id);

    /** Called with the menu open, each time the list is opened. */
    List<String> keyNames();
    void sendKeys(int position);

    /** Called with the menu open. */
    List<String> mouseModeNames();
    /** Which of them is in use, or -1. */
    int mouseModePosition();
    void setMouseMode(int position);

    void runCommand(int position);
    void quit();

    /** The headset volume, from 0 to maxHeadsetLevel. The menu stays open. */
    int maxHeadsetLevel();
    int headsetLevel();
    void setHeadsetLevel(int level);
}
