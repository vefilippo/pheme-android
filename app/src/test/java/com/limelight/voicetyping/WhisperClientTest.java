package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

public class WhisperClientTest {
    private static final String FULL = "{\"text\":\"ciao\",\"language\":\"it\",\"duration\":1.0,"
            + "\"compute_s\":0.5,\"no_speech_prob\":0.1,\"avg_logprob\":-0.3,"
            + "\"compression_ratio\":1.2}";
    private static final String OLD = "{\"text\":\"ciao\",\"language\":\"it\",\"duration\":1.0,"
            + "\"compute_s\":0.5}";

    private MockWebServer server;
    private final OkHttpClient http = new OkHttpClient();

    @Before public void setUp() throws IOException {
        server = new MockWebServer();
        server.start();
    }

    @After public void tearDown() throws IOException {
        server.shutdown();
    }

    private WhisperClient client(String token) {
        return new WhisperClient(http, server.url("/").toString(), token);
    }

    private void enqueue(String body) {
        server.enqueue(new MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/json").setBody(body));
    }

    /** Value of a simple multipart form field, or null when the part is absent. */
    private static String part(String body, String name) {
        int at = body.indexOf("name=\"" + name + "\"");
        if (at < 0) return null;
        int start = body.indexOf("\r\n\r\n", at) + 4;
        return body.substring(start, body.indexOf("\r\n--", start));
    }

    @Test public void sendsMultipartWithLanguagePromptTemperature() throws Exception {
        enqueue(FULL);
        client("t").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
        RecordedRequest req = server.takeRequest();
        assertEquals("POST", req.getMethod());
        assertEquals("/v1/audio/transcriptions", req.getPath());
        assertEquals("pheme-voice", req.getHeader("x-client-name"));
        assertEquals("Bearer t", req.getHeader("Authorization"));
        assertTrue(req.getHeader("Content-Type").startsWith("multipart/form-data"));
        String body = req.getBody().readString(StandardCharsets.ISO_8859_1);
        assertTrue(body.contains("name=\"file\"; filename="));
        assertTrue(body.contains("RIFF"));
        assertEquals("it", part(body, "language"));
        assertEquals(WhisperClient.PROMPT_IT, new String(
                part(body, "prompt").getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8));
        assertEquals("0", part(body, "temperature"));
        assertTrue(req.getBodySize() > 3244);
    }

    @Test public void noLanguageFieldWhenNull() throws Exception {
        enqueue(FULL);
        client("t").transcribe(new short[1600], null, WhisperClient.PROMPT_IT);
        String body = server.takeRequest().getBody().readString(StandardCharsets.ISO_8859_1);
        assertNull(part(body, "language"));
        assertEquals("0", part(body, "temperature"));
    }

    @Test public void noAuthHeaderWhenTokenEmpty() throws Exception {
        enqueue(FULL);
        enqueue(FULL);
        client("").transcribe(new short[1600], "en", WhisperClient.PROMPT_EN);
        client(null).transcribe(new short[1600], "en", WhisperClient.PROMPT_EN);
        RecordedRequest first = server.takeRequest();
        assertNull(first.getHeader("Authorization"));
        assertEquals("pheme-voice", first.getHeader("x-client-name"));
        assertNull(server.takeRequest().getHeader("Authorization"));
    }

    @Test public void parsesConfidence() throws Exception {
        enqueue(FULL);
        TranscriptionResult r = client("t").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
        assertEquals("ciao", r.text);
        assertEquals("it", r.language);
        assertEquals(0.1f, r.noSpeechProb, 1e-6f);
        assertEquals(-0.3f, r.avgLogprob, 1e-6f);
        assertEquals(1.2f, r.compressionRatio, 1e-6f);
        assertTrue(r.hasConfidence());
    }

    @Test public void oldServerResponseHasNullConfidence() throws Exception {
        enqueue(OLD);
        TranscriptionResult r = client("t").transcribe(new short[1600], null, WhisperClient.PROMPT_IT);
        assertEquals("ciao", r.text);
        assertEquals("it", r.language);
        assertNull(r.noSpeechProb);
        assertNull(r.avgLogprob);
        assertNull(r.compressionRatio);
        assertFalse(r.hasConfidence());
    }

    @Test public void missingOrNullConfidenceFieldIsNullNotNaN() throws Exception {
        enqueue("{\"text\":\"ciao\",\"language\":\"it\",\"no_speech_prob\":0.1,"
                + "\"avg_logprob\":null}");
        TranscriptionResult r = client("t").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
        assertEquals(0.1f, r.noSpeechProb, 1e-6f);
        assertNull(r.avgLogprob);
        assertNull(r.compressionRatio);
    }

    @Test public void nonNumericConfidenceThrows() {
        enqueue("{\"text\":\"ciao\",\"language\":\"it\",\"no_speech_prob\":\"high\"}");
        try {
            client("t").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
            fail("expected IOException");
        } catch (IOException expected) {
            // a malformed value is an error, never a silently skipped gate
        }
    }

    @Test public void nonFiniteConfidenceThrows() {
        enqueue("{\"text\":\"ciao\",\"compression_ratio\":NaN}");
        enqueue("{\"text\":\"ciao\",\"avg_logprob\":-1e999}");
        for (int i = 0; i < 2; i++) {
            try {
                client("t").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
                fail("expected IOException");
            } catch (IOException expected) {
                // NaN or infinity must never reach the safety gates
            }
        }
    }

    @Test public void missingTextThrows() {
        enqueue("{\"language\":\"it\"}");
        try {
            client("t").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
            fail("expected IOException");
        } catch (IOException expected) {
            // no text is not a valid transcription
        }
    }

    @Test public void non200Throws() {
        server.enqueue(new MockResponse().setResponseCode(401).setBody("{\"detail\":\"no\"}"));
        try {
            client("bad").transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
            fail("expected IOException");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("401"));
        }
    }

    @Test public void healthReturnsModel() throws Exception {
        enqueue("{\"status\":\"ok\",\"model\":\"large-v3-turbo\"}");
        assertEquals("large-v3-turbo", client("t").health());
        RecordedRequest req = server.takeRequest();
        assertEquals("GET", req.getMethod());
        assertEquals("/health", req.getPath());
        assertEquals("Bearer t", req.getHeader("Authorization"));
    }

    @Test public void baseUrlWithoutTrailingSlashWorks() throws Exception {
        enqueue("{\"model\":\"m\"}");
        String base = server.url("/").toString();
        new WhisperClient(http, base.substring(0, base.length() - 1), "").health();
        assertEquals("/health", server.takeRequest().getPath());
    }
}
