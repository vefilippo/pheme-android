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
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.TimeUnit;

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
        transcriber = new DiscoveringTranscriber(http, discovery, "pc", "", "Searching");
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

    /**
     * No override: a connection failure forgets the server; the engine then finds it again
     * (findServer) and the next utterance goes to the new port.
     */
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
        transcriber.findServer();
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

    @Test public void noRequestBeforeTheServerIsFound() throws Exception {
        try {
            transcribe();
            fail("expected IOException");
        } catch (IOException e) {
            assertEquals("Whisper server not found on pc", e.getMessage());
        }
        assertEquals(0, first.getRequestCount());
        assertEquals(0, second.getRequestCount());
    }

    /** A server that accepted the connection but is slow keeps its port: no forget, no re-scan. */
    @Test public void timeoutOnAnAcceptedConnectionKeepsTheServer() throws Exception {
        String key = WhisperDiscovery.KEY_PORT_PREFIX + "pc";
        OkHttpClient impatient = new OkHttpClient.Builder()
                .readTimeout(300, TimeUnit.MILLISECONDS).build();
        // Only the transcription is in a hurry: finding the server has the usual time
        WhisperDiscovery discovery = new WhisperDiscovery(new OkHttpClient(), prefs, 2,
                (host, port) -> port == WhisperDiscovery.FIRST_PORT ? firstBase : secondBase);
        transcriber = new DiscoveringTranscriber(impatient, discovery, "pc", "", "Searching");
        answer(first, 200, HEALTH);
        transcriber.findServer();
        first.enqueue(new MockResponse().setBody(RESULT).setHeadersDelay(2, TimeUnit.SECONDS));
        try {
            transcribe();
            fail("expected IOException");
        } catch (IOException e) {
            assertFalse(DiscoveringTranscriber.isConnectFailure((IOException) e.getCause()));
        }
        assertTrue(transcriber.hasServer());
        assertEquals(WhisperDiscovery.FIRST_PORT, prefs.getInt(key, -1));
    }

    @Test public void onlyConnectFailuresCount() {
        assertTrue(DiscoveringTranscriber.isConnectFailure(new ConnectException("refused")));
        assertTrue(DiscoveringTranscriber.isConnectFailure(new UnknownHostException("pc")));
        assertTrue(DiscoveringTranscriber.isConnectFailure(new NoRouteToHostException("pc")));
        assertTrue(DiscoveringTranscriber.isConnectFailure(new SocketTimeoutException("connect timed out")));
        assertTrue(DiscoveringTranscriber.isConnectFailure(
                new SocketTimeoutException("failed to connect to /192.168.1.5 (port 8767) after 10000ms")));
        assertFalse(DiscoveringTranscriber.isConnectFailure(new SocketTimeoutException("timeout")));
        assertFalse(DiscoveringTranscriber.isConnectFailure(new SocketTimeoutException("Read timed out")));
        assertFalse(DiscoveringTranscriber.isConnectFailure(new InterruptedIOException("timeout")));
        assertFalse(DiscoveringTranscriber.isConnectFailure(new IOException("unexpected end of stream")));
        assertFalse(DiscoveringTranscriber.isConnectFailure(new WhisperClient.BadResponseException("HTTP 503")));
    }
}
