package com.limelight.voicetyping;

import android.content.SharedPreferences;

/**
 * Voice typing settings from the app's default preferences. The token is a secret: never log it
 * or show it in a summary.
 */
public final class VoiceTypingConfig {
    public static final String KEY_SERVER_URL = "voice_typing_server_url";
    public static final String KEY_SERVER_TOKEN = "voice_typing_server_token";
    public static final String KEY_ENTER_FIRST = "voice_typing_enter_first";
    public static final String KEY_TEST = "voice_typing_test";

    /** Trimmed, without a trailing "/"; "" when unset. */
    public final String serverUrl;
    /** Trimmed; "" when the server has no authentication. */
    public final String token;
    /** Press Enter to open the game chat before typing. */
    public final boolean enterFirst;

    VoiceTypingConfig(String serverUrl, String token, boolean enterFirst) {
        this.serverUrl = serverUrl;
        this.token = token;
        this.enterFirst = enterFirst;
    }

    public static VoiceTypingConfig from(SharedPreferences defaultPrefs) {
        String url = trimmed(defaultPrefs.getString(KEY_SERVER_URL, ""));
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        return new VoiceTypingConfig(url, trimmed(defaultPrefs.getString(KEY_SERVER_TOKEN, "")),
                defaultPrefs.getBoolean(KEY_ENTER_FIRST, false));
    }

    /** True when the address is an http(s) URL. */
    public boolean isConfigured() {
        return serverUrl.startsWith("http://") || serverUrl.startsWith("https://");
    }

    private static String trimmed(String s) {
        return s == null ? "" : s.trim();
    }
}
