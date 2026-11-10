package com.limelight.voicetyping;

import java.io.IOException;

import okhttp3.OkHttpClient;

/**
 * Transcribes with the Whisper server found on the streamed PC by {@link WhisperDiscovery}. A
 * connection failure drops the server (and its cached port), so the engine finds it again; an
 * answer with an HTTP error keeps it. Used from the engine's transcription thread only.
 */
public final class DiscoveringTranscriber implements VoiceTypingEngine.Transcriber,
        VoiceTypingEngine.ServerFinder {
    private final OkHttpClient http;
    private final WhisperDiscovery discovery;
    private final String host;
    private final String token;
    /** Null until found and after a connection failure. */
    private volatile WhisperClient client;
    private volatile String baseUrl;

    /** {@code token} may be null or empty for a server without authentication. */
    public DiscoveringTranscriber(OkHttpClient http, WhisperDiscovery discovery, String host,
                                  String token) {
        this.http = http;
        this.discovery = discovery;
        this.host = host;
        this.token = token;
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
    public TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt)
            throws IOException {
        if (client == null) findServer();
        WhisperClient c = client;
        String url = baseUrl;
        try {
            return c.transcribe(pcm16k, lang, prompt);
        } catch (WhisperClient.BadResponseException e) {
            throw new IOException(url + " (" + e.getMessage() + ")", e);
        } catch (IOException e) {
            client = null;
            // Interrupted means the run stopped: the server may well be fine, keep its port.
            if (!Thread.currentThread().isInterrupted()) discovery.forget(host);
            String reason = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            throw new IOException(url + " (" + reason + ")", e);
        }
    }
}
