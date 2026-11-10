package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class DiscoveringTranscriberTest {
    private static final String HEALTH = "{\"status\":\"ok\",\"model\":\"large-v3\"}";
    private static final String RESULT = "{\"text\":\"ciao\",\"language\":\"it\","
            + "\"no_speech_prob\":0.1,\"avg_logprob\":-0.3,\"compression_ratio\":1.2}";
    private static final String HTML_NOT_WHISPER = "<html>other</html>";

    /** Port FIRST_PORT is first, FIRST_PORT + 1 is second. */
    private MockWebServer first;
    private MockWebServer second;
    private String firstBase;
    private String secondBase;
    private SharedPreferences prefs;
    private DiscoveringTranscriber transcriber;

    @Before public void setUp() throws IOException {
        prefs = ((Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_discovering_transcriber", 0);
        prefs.edit().clear().commit();
        first = new MockWebServer();
        first.start();
        second = new MockWebServer();
        second.start();
        firstBase = base(first);
        secondBase = base(second);
        OkHttpClient http = new OkHttpClient();
        WhisperDiscovery discovery = new WhisperDiscovery(http, prefs, 2,
                (host, port) -> port == WhisperDiscovery.FIRST_PORT ? firstBase : secondBase);
        transcriber = new DiscoveringTranscriber(http, discovery, "pc", "");
    }

    @After public void tearDown() throws IOException {
        first.shutdown();
        second.shutdown();
    }

    private static String base(MockWebServer s) {
        String url = s.url("").toString();
        return url.substring(0, url.length() - 1);
    }

    private static void answer(MockWebServer s, int code, String body) {
        s.enqueue(new MockResponse().setResponseCode(code).setBody(body));
    }

    private void transcribe() throws IOException {
        transcriber.transcribe(new short[1600], "it", WhisperClient.PROMPT_IT);
    }

    /** No override: a connection failure forgets the server and the next utterance finds it again. */
    @Test public void connectionFailureForgetsTheServerAndTheNextUtteranceRediscovers() throws Exception {
        answer(first, 200, HEALTH);
        transcriber.findServer();
        assertTrue(transcriber.hasServer());
        first.shutdown(); // the server went away (it restarts on another port)
        try {
            transcribe();
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith(firstBase + " ("));
        }
        assertFalse(transcriber.hasServer());

        answer(second, 200, HEALTH);
        answer(second, 200, RESULT);
        transcribe();
        assertTrue(transcriber.hasServer());
        assertEquals("/health", second.takeRequest().getPath());
        assertEquals("/v1/audio/transcriptions", second.takeRequest().getPath());
    }

    @Test public void cachedPortIsForgottenAfterAConnectionFailure() throws Exception {
        String key = WhisperDiscovery.KEY_PORT_PREFIX + "pc";
        answer(first, 200, HTML_NOT_WHISPER);
        answer(second, 200, HEALTH);
        transcriber.findServer();
        assertEquals(WhisperDiscovery.FIRST_PORT + 1, prefs.getInt(key, -1));
        second.shutdown();
        try {
            transcribe();
            fail("expected IOException");
        } catch (IOException expected) {
        }
        assertFalse(prefs.contains(key));
    }

    @Test public void httpErrorKeepsTheServer() throws Exception {
        answer(first, 200, HEALTH);
        transcriber.findServer();
        answer(first, 503, "{\"detail\":\"busy\"}");
        try {
            transcribe();
            fail("expected IOException");
        } catch (IOException e) {
            assertEquals(firstBase + " (HTTP 503)", e.getMessage());
        }
        assertTrue(transcriber.hasServer());
        answer(first, 200, RESULT);
        transcribe();
        assertEquals(3, first.getRequestCount()); // health, failed, retried: no new discovery
        assertEquals(0, second.getRequestCount());
    }
}
