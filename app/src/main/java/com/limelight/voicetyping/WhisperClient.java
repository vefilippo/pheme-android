package com.limelight.voicetyping;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Client for the Whisper server's OpenAI-style transcription endpoint. Works with servers that
 * ignore the language/prompt/temperature fields and return no confidence (fields stay null).
 * Blocking: call from a worker thread. Transcript text is never logged.
 */
public final class WhisperClient {
    public static final String PROMPT_IT = "Chat di gioco World of Warcraft.";
    public static final String PROMPT_EN = "World of Warcraft game chat.";

    static final int CALL_TIMEOUT_MS = 15_000;
    private static final int SAMPLE_RATE = 16_000;
    static final String CLIENT_NAME = "pheme-voice";
    private static final MediaType WAV = MediaType.get("audio/wav");

    /**
     * The server answered, but not as expected (an HTTP error, a malformed body). Any other
     * IOException means the server could not be reached.
     */
    public static final class BadResponseException extends IOException {
        BadResponseException(String message) {
            super(message);
        }

        BadResponseException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final OkHttpClient http;
    private final String baseUrl;
    private final String token;

    /** {@code token} may be null or empty for a server without authentication. */
    public WhisperClient(OkHttpClient http, String baseUrl, String token) {
        this.http = http.newBuilder().callTimeout(CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS).build();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.token = token;
    }

    /**
     * Transcribes one utterance. {@code languageOrNull} forces the language ("it"/"en"); null lets
     * the server detect it. Throws on a network error, a non-200 response or a malformed body.
     */
    public TranscriptionResult transcribe(short[] pcm16k, String languageOrNull, String prompt)
            throws IOException {
        MultipartBody.Builder form = new MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", "utterance.wav",
                        RequestBody.create(Wav.encode(pcm16k, SAMPLE_RATE), WAV))
                .addFormDataPart("prompt", prompt)
                .addFormDataPart("temperature", "0");
        if (languageOrNull != null) form.addFormDataPart("language", languageOrNull);
        JsonObject json = execute(request("/v1/audio/transcriptions").post(form.build()));

        String text = string(json, "text");
        if (text == null) throw new BadResponseException("Transcription response has no text");
        return new TranscriptionResult(text, string(json, "language"),
                number(json, "no_speech_prob"), number(json, "avg_logprob"),
                number(json, "compression_ratio"));
    }

    /** Returns the model name the server reports on {@code /health}. */
    public String health() throws IOException {
        String model = string(execute(request("/health").get()), "model");
        if (model == null) throw new BadResponseException("Health response has no model");
        return model;
    }

    private Request.Builder request(String path) {
        Request.Builder b = new Request.Builder().url(baseUrl + path)
                .header("x-client-name", CLIENT_NAME);
        if (token != null && !token.isEmpty()) b.header("Authorization", "Bearer " + token);
        return b;
    }

    private JsonObject execute(Request.Builder request) throws IOException {
        try (Response response = http.newCall(request.build()).execute()) {
            if (response.code() != 200) throw new BadResponseException("HTTP " + response.code());
            ResponseBody body = response.body();
            if (body == null) throw new BadResponseException("Empty response");
            JsonElement root = JsonParser.parseString(body.string());
            if (!root.isJsonObject()) throw new BadResponseException("Response is not a JSON object");
            return root.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new BadResponseException("Malformed JSON response", e);
        }
    }

    /** The string value of {@code key}, or null when absent or JSON null. */
    private static String string(JsonObject json, String key) throws IOException {
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return null;
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) {
            throw new BadResponseException("Field " + key + " is not a string");
        }
        return e.getAsString();
    }

    /**
     * The finite number value of {@code key}, or null when absent or JSON null. Never NaN: a
     * non-numeric or non-finite value is a malformed response, not a skipped safety gate.
     */
    private static Float number(JsonObject json, String key) throws IOException {
        JsonElement e = json.get(key);
        if (e == null || e.isJsonNull()) return null;
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) {
            throw new BadResponseException("Field " + key + " is not a number");
        }
        float v;
        try {
            v = e.getAsFloat();
        } catch (NumberFormatException nfe) {
            throw new BadResponseException("Field " + key + " is not a number", nfe);
        }
        if (Float.isNaN(v) || Float.isInfinite(v)) {
            throw new BadResponseException("Field " + key + " is not finite");
        }
        return v;
    }
}
