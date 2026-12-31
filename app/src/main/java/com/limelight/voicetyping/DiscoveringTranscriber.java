package com.limelight.voicetyping;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.PortUnreachableException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;

import okhttp3.OkHttpClient;

/**
 * Transcribes with the Whisper server found on the streamed PC by {@link WhisperDiscovery}. The
 * engine finds the server ({@link #findServer()}) before the first request and again whenever
 * {@link #hasServer()} turns false. Only a failure to connect drops the server (and its cached
 * port); an HTTP error or a timeout on an accepted connection keeps it. Used from the engine's
 * transcription thread only.
 */
public final class DiscoveringTranscriber implements VoiceTypingEngine.Transcriber,
        VoiceTypingEngine.ServerFinder {
    private final OkHttpClient http;
    private final WhisperDiscovery discovery;
    private final String host;
    private final String token;
    private final String searchNote;
    /** Null until found and after a connection failure. */
    private volatile WhisperClient client;
    private volatile String baseUrl;

    /**
     * {@code token} may be null or empty for a server without authentication. {@code searchNote} is
     * what the user reads while the server is searched for.
     */
    public DiscoveringTranscriber(OkHttpClient http, WhisperDiscovery discovery, String host,
                                  String token, String searchNote) {
        this.http = http;
        this.discovery = discovery;
        this.host = host;
        this.token = token;
        this.searchNote = searchNote;
    }

    @Override
    public void findServer() throws IOException {
        String url = discovery.find(host);
        baseUrl = url;
        client = new WhisperClient(http, url, token);
    }

    @Override
    public boolean hasServer() {
        return client != null;
    }

    @Override
    public String searchNote() {
        return searchNote;
    }

    /**
     * The engine only sends after {@link #findServer()} succeeded, so there is no lazy search
     * here: finding belongs to the engine, which backs off and reports it.
     */
    @Override
    public TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt)
            throws IOException {
        WhisperClient c = client;
        String url = baseUrl;
        if (c == null) throw new IOException("Whisper server not found on " + host);
        try {
            return c.transcribe(pcm16k, lang, prompt);
        } catch (IOException e) {
            if (isConnectFailure(e)) {
                client = null;
                discovery.forget(host);
            }
            String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            throw new IOException(url + " (" + reason + ")", e);
        }
    }

    /**
     * True when the request never reached a server: refused, unreachable, unknown host, or a
     * connect timeout (OkHttp reports that as a SocketTimeoutException mentioning "connect").
     * A read or call timeout means the server accepted the connection: false.
     */
    static boolean isConnectFailure(IOException e) {
        if (e instanceof ConnectException || e instanceof NoRouteToHostException
                || e instanceof PortUnreachableException || e instanceof UnknownHostException) {
            return true;
        }
        if (e instanceof SocketTimeoutException) {
            String m = e.getMessage();
            return m != null && m.toLowerCase(Locale.ROOT).contains("connect");
        }
        return false;
    }
}
