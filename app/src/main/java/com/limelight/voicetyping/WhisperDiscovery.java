package com.limelight.voicetyping;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.limelight.LimeLog;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Finds the Whisper server on the streamed PC: it binds the first free port in
 * {@link #FIRST_PORT}..{@link #FIRST_PORT}+{@link #PORT_COUNT}-1, so each port's {@code /health}
 * is probed in turn until one answers like Whisper. The port found is cached per host in the
 * {@code voice_typing} preferences and tried first next time. Blocking: call from a worker thread.
 */
public final class WhisperDiscovery {
    public static final int FIRST_PORT = 8765;
    public static final int PORT_COUNT = 20;
    /** Read timeout of one probe. */
    public static final int PROBE_TIMEOUT_MS = 400;
    /** Connect timeout of one probe: the PC is on the LAN, so a live port answers well within it. */
    public static final int PROBE_CONNECT_TIMEOUT_MS = 250;

    static final String KEY_PORT_PREFIX = "whisper_port_";
    private static final String KEY_LAST_HOST = "last_stream_host";
    /** Enough for any /health answer; a big page from another server is not read further. */
    private static final long MAX_PROBE_BODY = 16 * 1024;

    /** The base URL of a port on a host; tests map ports to mock servers. */
    interface PortUrl {
        String baseUrl(String host, int port);
    }

    private final OkHttpClient probeHttp;
    private final SharedPreferences prefs;
    private final int portCount;
    private final PortUrl portUrl;

    /** {@code prefs} are the {@code voice_typing} preferences ({@link #prefs(Context)}). */
    public WhisperDiscovery(OkHttpClient http, SharedPreferences prefs) {
        this(http, prefs, PORT_COUNT, WhisperDiscovery::defaultBaseUrl);
    }

    WhisperDiscovery(OkHttpClient http, SharedPreferences prefs, int portCount, PortUrl portUrl) {
        this.probeHttp = http.newBuilder()
                .connectTimeout(PROBE_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(PROBE_CONNECT_TIMEOUT_MS + PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .build();
        this.prefs = prefs;
        this.portCount = portCount;
        this.portUrl = portUrl;
    }

    /** The {@code voice_typing} preferences, where the cache and the last streamed host live. */
    public static SharedPreferences prefs(Context context) {
        return context.getApplicationContext()
                .getSharedPreferences(VoiceTypingState.PREFS, Context.MODE_PRIVATE);
    }

    /** Remembers the PC of the stream that just started, for the settings Test button. */
    public static void rememberStreamHost(SharedPreferences prefs, String host) {
        if (host != null && !host.trim().isEmpty()) {
            prefs.edit().putString(KEY_LAST_HOST, host.trim()).apply();
        }
    }

    /** The PC of the last stream, or null when no stream has run yet. */
    public static String lastStreamHost(SharedPreferences prefs) {
        String host = prefs.getString(KEY_LAST_HOST, null);
        return host == null || host.isEmpty() ? null : host;
    }

    /**
     * Returns the base URL ({@code http://host:port}) of the Whisper server on {@code host}: the
     * cached port when it still answers, otherwise the first port that answers like Whisper.
     */
    public String find(String host) throws IOException {
        String key = KEY_PORT_PREFIX + host;
        int cached = prefs.getInt(key, -1);
        if (cached >= FIRST_PORT && cached < FIRST_PORT + portCount) {
            String url = portUrl.baseUrl(host, cached);
            if (probe(url)) return url;
        }
        for (int port = FIRST_PORT; port < FIRST_PORT + portCount; port++) {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("Whisper server search stopped");
            }
            if (port == cached) continue; // just failed
            String url = portUrl.baseUrl(host, port);
            if (probe(url)) {
                prefs.edit().putInt(key, port).apply();
                LimeLog.info("Voice typing: Whisper server found at " + url);
                return url;
            }
        }
        prefs.edit().remove(key).apply();
        throw new IOException("Whisper server not found on " + host);
    }

    /** Drops the cached port of {@code host}, after a connection failure. */
    public void forget(String host) {
        prefs.edit().remove(KEY_PORT_PREFIX + host).apply();
    }

    /** A Whisper {@code /health} answer: HTTP 200, a JSON object, status "ok" and a string model. */
    static boolean looksLikeWhisper(int httpCode, String body) {
        if (httpCode != 200 || body == null) return false;
        try {
            JsonElement root = JsonParser.parseString(body);
            if (!root.isJsonObject()) return false;
            JsonObject json = root.getAsJsonObject();
            return isString(json.get("status")) && "ok".equals(json.get("status").getAsString())
                    && isString(json.get("model"));
        } catch (JsonParseException | IllegalStateException e) {
            return false;
        }
    }

    private boolean probe(String baseUrl) {
        Request request = new Request.Builder().url(baseUrl + "/health")
                .header("x-client-name", WhisperClient.CLIENT_NAME).get().build();
        try (Response response = probeHttp.newCall(request).execute()) {
            return looksLikeWhisper(response.code(), response.peekBody(MAX_PROBE_BODY).string());
        } catch (IOException | RuntimeException e) {
            return false; // nothing there, or not an HTTP server
        }
    }

    private static boolean isString(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isString();
    }

    private static String defaultBaseUrl(String host, int port) {
        // An IPv6 literal needs brackets in a URL.
        String h = host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host;
        return "http://" + h + ":" + port;
    }
}
