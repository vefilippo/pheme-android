package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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
public class WhisperDiscoveryTest {
    private static final String WHISPER = "{\"status\":\"ok\",\"model\":\"large-v3\",\"final_pass\":true}";
    private static final String HTML = "<!doctype html><html><body>Other app</body></html>";
    private static final String OTHER_JSON = "{\"status\":\"ok\",\"version\":\"2.1\"}";

    /** One mock server per port: port FIRST_PORT + i is servers[i]. */
    private final MockWebServer[] servers = new MockWebServer[3];
    private SharedPreferences prefs;
    private WhisperDiscovery discovery;

    @Before public void setUp() throws IOException {
        prefs = ((Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_whisper_discovery", 0);
        prefs.edit().clear().commit();
        for (int i = 0; i < servers.length; i++) {
            servers[i] = new MockWebServer();
            servers[i].start();
        }
        discovery = new WhisperDiscovery(new OkHttpClient(), prefs, servers.length,
                (host, port) -> base(port - WhisperDiscovery.FIRST_PORT));
    }

    @After public void tearDown() throws IOException {
        for (MockWebServer s : servers) s.shutdown();
    }

    private String base(int i) {
        String url = servers[i].url("").toString();
        return url.substring(0, url.length() - 1);
    }

    private void answer(int i, int code, String body) {
        servers[i].enqueue(new MockResponse().setResponseCode(code).setBody(body));
    }

    @Test public void findsTheServerOnTheThirdPort() throws Exception {
        answer(0, 200, HTML);
        answer(1, 200, OTHER_JSON);
        answer(2, 200, WHISPER);
        assertEquals(base(2), discovery.find("pc"));
        assertEquals("/health", servers[2].takeRequest().getPath());
        assertEquals("pheme-voice", servers[0].takeRequest().getHeader("x-client-name"));
    }

    @Test public void usesTheCachedPortFirstWithoutAScan() throws Exception {
        answer(0, 200, HTML);
        answer(1, 200, OTHER_JSON);
        answer(2, 200, WHISPER);
        discovery.find("pc");
        answer(2, 200, WHISPER);
        assertEquals(base(2), discovery.find("pc"));
        assertEquals(1, servers[0].getRequestCount());
        assertEquals(1, servers[1].getRequestCount());
        assertEquals(2, servers[2].getRequestCount());
    }

    @Test public void cacheIsPerHost() throws Exception {
        answer(0, 200, HTML);
        answer(1, 200, OTHER_JSON);
        answer(2, 200, WHISPER);
        discovery.find("pc");
        answer(0, 200, WHISPER);
        assertEquals(base(0), discovery.find("other-pc")); // scanned from the first port
    }

    @Test public void rescansWhenTheCachedPortFails() throws Exception {
        answer(0, 200, HTML);
        answer(1, 200, OTHER_JSON);
        answer(2, 200, WHISPER);
        discovery.find("pc");
        answer(2, 503, "{\"detail\":\"loading\"}");
        answer(0, 200, HTML);
        answer(1, 200, WHISPER);
        assertEquals(base(1), discovery.find("pc"));
        assertEquals(2, servers[2].getRequestCount()); // the failed cached port is not probed twice
        // The new port is cached.
        answer(1, 200, WHISPER);
        assertEquals(base(1), discovery.find("pc"));
        assertEquals(2, servers[0].getRequestCount());
    }

    @Test public void forgetDropsTheCachedPort() throws Exception {
        answer(0, 200, HTML);
        answer(1, 200, OTHER_JSON);
        answer(2, 200, WHISPER);
        discovery.find("pc");
        discovery.forget("pc");
        answer(0, 200, WHISPER);
        assertEquals(base(0), discovery.find("pc"));
        assertEquals(1, servers[2].getRequestCount());
    }

    @Test public void notFoundThrows() {
        answer(0, 200, HTML);
        answer(1, 200, OTHER_JSON);
        answer(2, 404, "not found");
        try {
            discovery.find("pc");
            fail("expected IOException");
        } catch (IOException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("not found on pc"));
        }
    }

    @Test public void lastStreamHostIsRemembered() {
        assertNull(WhisperDiscovery.lastStreamHost(prefs));
        WhisperDiscovery.rememberStreamHost(prefs, " 192.168.178.10 ");
        assertEquals("192.168.178.10", WhisperDiscovery.lastStreamHost(prefs));
        WhisperDiscovery.rememberStreamHost(prefs, "");
        assertEquals("192.168.178.10", WhisperDiscovery.lastStreamHost(prefs));
    }

    @Test public void looksLikeWhisperAcceptsOnlyAWhisperHealthAnswer() {
        assertTrue(WhisperDiscovery.looksLikeWhisper(200, "{\"status\":\"ok\",\"model\":\"large-v3\"}"));
        assertFalse(WhisperDiscovery.looksLikeWhisper(200, HTML));
        assertFalse(WhisperDiscovery.looksLikeWhisper(200, "{\"status\":\"ok\"}"));
        assertFalse(WhisperDiscovery.looksLikeWhisper(503, "{\"status\":\"ok\",\"model\":\"large-v3\"}"));
        assertFalse(WhisperDiscovery.looksLikeWhisper(200, "{\"status\":\"ok\",\"model\":3}"));
        assertFalse(WhisperDiscovery.looksLikeWhisper(200, "{\"status\":\"starting\",\"model\":\"x\"}"));
        assertFalse(WhisperDiscovery.looksLikeWhisper(200, "[]"));
        assertFalse(WhisperDiscovery.looksLikeWhisper(200, ""));
    }
}
