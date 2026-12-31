package com.limelight.nvstream.http;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.os.Looper;

import com.limelight.R;
import com.limelight.nvstream.ConnectionContext;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.shadows.ShadowMoonBridge;
import com.limelight.utils.ServerHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.crypto.spec.SecretKeySpec;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;

/** Failed requests are printed to logcat and shown on screen, so they must not carry secrets. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = {ShadowMoonBridge.class})
public class NvHTTPErrorTest {
    private static final String KEY_HEX = "5A5A5A5A5A5A5A5A5A5A5A5A5A5A5A5A";
    private static final int KEY_ID = 1234567891;
    private static final String UNIQUE_ID = "feedfacecafebeef";

    private MockWebServer server;
    private NvHTTP http;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        final HttpUrl url = server.url("/");
        LimelightCryptoProvider crypto = new LimelightCryptoProvider() {
            @Override public X509Certificate getClientCertificate() { return null; }
            @Override public PrivateKey getClientPrivateKey() { return null; }
            @Override public byte[] getPemEncodedClientCertificate() { return new byte[0]; }
            @Override public String encodeBase64String(byte[] data) { return ""; }
        };
        // Plain HTTP also for the calls that use HTTPS: the test server has no certificate.
        http = new NvHTTP(new ComputerDetails.AddressTuple(url.host(), url.port()), url.port(),
                UNIQUE_ID, null, crypto) {
            @Override public HttpUrl getHttpsUrl(boolean likelyOnline) { return url; }
        };
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void launch404KeepsTheSessionKeyOutOfTheError() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(404));

        IOException e = assertThrows(FileNotFoundException.class, this::launch);

        assertRequestCarriedTheKey();
        assertNoSecrets(e);
        assertTrue(e.getMessage(), e.getMessage().endsWith("/launch"));
    }

    @Test
    public void otherLaunchFailuresKeepTheSessionKeyOutOfTheError() throws Exception {
        MockResponse[] failures = {
                new MockResponse().setResponseCode(500),
                new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST),
                new MockResponse().setBody("<root status_code=\"503\" status_message=\"Busy\"></root>"),
                new MockResponse().setBody("<root status_code=\"200\"></root>"),
                new MockResponse().setBody("not xml"),
        };
        for (MockResponse failure : failures) {
            server.enqueue(failure);
            Exception e = assertThrows(Exception.class, this::launch);
            assertRequestCarriedTheKey();
            assertNoSecrets(e);
        }
    }

    @Test
    public void pairing404KeepsThePairingDataOutOfTheError() {
        server.enqueue(new MockResponse().setResponseCode(404));

        IOException e = assertThrows(FileNotFoundException.class, () -> http.executePairingCommand(
                "phrase=getservercert&salt=" + KEY_HEX + "&otpauth=" + KEY_HEX, true));

        assertNoSecrets(e);
    }

    @Test
    public void failedQuit_isExplained_withoutTheTechnicalDetail() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(404));
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        CountDownLatch failed = new CountDownLatch(1);

        ServerHelper.doQuit(activity, http, "Desktop", null, failed::countDown);

        assertTrue(failed.await(60, TimeUnit.SECONDS));
        String expected = activity.getString(R.string.screens_error_not_understood);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        do {
            Thread.sleep(20);
            Shadows.shadowOf(Looper.getMainLooper()).idle();
        } while (!expected.equals(ShadowToast.getTextOfLatestToast()) && System.nanoTime() < deadline);
        assertEquals(expected, ShadowToast.getTextOfLatestToast());
    }

    /** Until it returns, nothing can be started on that PC. */
    @Test
    public void quitToAPcThatNeverAnswers_returns() throws Exception {
        OkHttpClient quit = ReflectionHelpers.getField(http, "httpClientQuit");
        assertEquals(30_000, quit.callTimeoutMillis());
        assertEquals(0, quit.readTimeoutMillis());
        OkHttpClient others = ReflectionHelpers.getField(http, "httpClientLongConnectNoReadTimeout");
        assertEquals(0, others.callTimeoutMillis());
        assertEquals(0, others.readTimeoutMillis());

        // Not in real time
        ReflectionHelpers.setField(http, "httpClientQuit", quit.newBuilder().callTimeout(300, TimeUnit.MILLISECONDS).build());
        server.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE));
        assertThrows(IOException.class, http::quitApp);
    }

    private void launch() throws Exception {
        ConnectionContext context = new ConnectionContext();
        context.streamConfig = new StreamConfiguration.Builder()
                .setAudioConfiguration(new MoonBridge.AudioConfiguration(2, 0x3))
                .build();
        context.negotiatedWidth = 1920;
        context.negotiatedHeight = 1080;
        byte[] key = new byte[16];
        Arrays.fill(key, (byte) 0x5A);
        context.riKey = new SecretKeySpec(key, "AES");
        context.riKeyId = KEY_ID;
        http.launchApp(context, "launch", null, 1, false);
    }

    private void assertRequestCarriedTheKey() throws InterruptedException {
        RecordedRequest request = server.takeRequest(60, TimeUnit.SECONDS);
        assertNotNull(request);
        assertTrue(request.getPath(), request.getPath().contains("rikey=" + KEY_HEX));
    }

    /** Checks what printStackTrace() writes, causes included, and what is shown on screen. */
    private static void assertNoSecrets(Exception e) {
        StringWriter trace = new StringWriter();
        e.printStackTrace(new PrintWriter(trace));
        String printed = trace + "\n" + e.getMessage();
        for (String secret : new String[] {"rikey", "salt=", "otpauth", KEY_HEX,
                String.valueOf(KEY_ID), UNIQUE_ID}) {
            assertFalse(printed, printed.contains(secret));
        }
    }
}
