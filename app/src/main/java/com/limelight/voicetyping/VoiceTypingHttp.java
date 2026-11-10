package com.limelight.voicetyping;

import okhttp3.OkHttpClient;

/** The one HTTP client (connection pool, dispatcher) for voice typing: engines and the settings test. */
public final class VoiceTypingHttp {
    public static final OkHttpClient CLIENT = new OkHttpClient();

    private VoiceTypingHttp() {
    }
}
