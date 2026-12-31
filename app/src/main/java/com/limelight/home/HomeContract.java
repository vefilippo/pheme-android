package com.limelight.home;

/** What other screens, shortcuts and TV channels tell the home screen, and the names of what it stores. */
public final class HomeContract {
    // Saved in shortcuts and TV channels: the values can't change
    public static final String NAME_EXTRA = "Name";
    public static final String UUID_EXTRA = "UUID";
    public static final String NEW_PAIR_EXTRA = "NewPair";
    public static final String SHOW_HIDDEN_APPS_EXTRA = "ShowHiddenApps";

    /** Preference file: for each PC's uuid, the set of its hidden app IDs. */
    public static final String HIDDEN_APPS_PREF_FILENAME = "HiddenApps";

    /** Preference file of the home screen. */
    public static final String HOME_PREF_FILENAME = "Home";
    /** The uuid of the PC chosen last. */
    public static final String LAST_CONSOLE_PREF = "last_console";

    private HomeContract() {}
}
