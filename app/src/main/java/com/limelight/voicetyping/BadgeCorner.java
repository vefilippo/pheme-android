package com.limelight.voicetyping;

import android.content.SharedPreferences;
import android.view.Gravity;

/**
 * The screen corner the voice typing badge sits in. Chosen in the settings or, during a stream,
 * stepped to the next corner from the in-stream menu; both write the same preference.
 */
public enum BadgeCorner {
    TOP_RIGHT("top_right", Gravity.TOP | Gravity.END),
    BOTTOM_RIGHT("bottom_right", Gravity.BOTTOM | Gravity.END),
    BOTTOM_LEFT("bottom_left", Gravity.BOTTOM | Gravity.START),
    TOP_LEFT("top_left", Gravity.TOP | Gravity.START);

    /** Must match the ListPreference in preferences.xml. */
    public static final String PREF_KEY = "voice_typing_badge_corner";

    private final String value;
    private final int gravity;

    BadgeCorner(String value, int gravity) {
        this.value = value;
        this.gravity = gravity;
    }

    /** The preference value, e.g. "bottom_left". */
    public String value() {
        return value;
    }

    /** FrameLayout gravity for this corner. */
    public int gravity() {
        return gravity;
    }

    public boolean isTop() {
        return (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP;
    }

    /** The next corner going clockwise round the screen. */
    public BadgeCorner next() {
        BadgeCorner[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    /** The corner for a preference value; top right for a missing or unknown value. */
    public static BadgeCorner fromValue(String value) {
        for (BadgeCorner c : values()) {
            if (c.value.equals(value)) return c;
        }
        return TOP_RIGHT;
    }

    public static BadgeCorner load(SharedPreferences prefs) {
        return fromValue(prefs.getString(PREF_KEY, null));
    }

    public void save(SharedPreferences prefs) {
        prefs.edit().putString(PREF_KEY, value).apply();
    }
}
