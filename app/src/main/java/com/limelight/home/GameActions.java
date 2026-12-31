package com.limelight.home;

import android.os.Build;

import java.util.ArrayList;
import java.util.List;

/** What a game offers: the actions in its menu, in order, and what OK does on it. */
public final class GameActions {
    public enum Id {
        RESUME, START_PC_SCREEN, START_VIRTUAL, QUIT, QUIT_START_PC_SCREEN, QUIT_START_VIRTUAL,
        HIDE, UNHIDE, DETAILS, SHORTCUT, EXPORT
    }

    public enum Press { START, RESUME, OPEN_MENU }

    private GameActions() {}

    /**
     * @param runningAppId the game running on the PC, or 0
     * @param useVirtualDisplay the setting that makes the virtual display the default for starting
     * @param sdk the device's Android version
     */
    public static List<Id> forGame(int appId, boolean hidden, int runningAppId, boolean useVirtualDisplay,
                                   int sdk) {
        List<Id> actions = new ArrayList<>();

        if (runningAppId == 0) {
            // OK already starts on the default display, so the menu offers the other one
            actions.add(useVirtualDisplay ? Id.START_PC_SCREEN : Id.START_VIRTUAL);
        }
        else if (runningAppId == appId) {
            actions.add(Id.RESUME);
            actions.add(Id.QUIT);
        }
        else if (useVirtualDisplay) {
            actions.add(Id.QUIT_START_VIRTUAL);
            actions.add(Id.QUIT_START_PC_SCREEN);
        }
        else {
            actions.add(Id.QUIT_START_PC_SCREEN);
            actions.add(Id.QUIT_START_VIRTUAL);
        }

        // The running game can't be hidden, only brought back if it already is
        if (runningAppId != appId || hidden) {
            actions.add(hidden ? Id.UNHIDE : Id.HIDE);
        }

        actions.add(Id.DETAILS);
        if (sdk >= Build.VERSION_CODES.O) {
            actions.add(Id.SHORTCUT);
        }
        actions.add(Id.EXPORT);
        return actions;
    }

    public static Press onPress(int appId, int runningAppId, boolean quickResume) {
        if (runningAppId == 0) {
            return Press.START;
        }
        return quickResume && runningAppId == appId ? Press.RESUME : Press.OPEN_MENU;
    }
}
