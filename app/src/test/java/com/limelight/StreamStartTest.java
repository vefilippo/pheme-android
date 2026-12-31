package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.binding.PlatformBinding;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.NvConnectionListener;
import com.limelight.nvstream.StreamConfiguration;
import com.limelight.nvstream.StreamProblem;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.av.video.VideoDecoderRenderer;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.HostHttpResponseException;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.StreamContainer;
import com.limelight.utils.SpinnerDialog;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.net.SocketTimeoutException;
import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;

/** A stream that can't start: what the user reads, and when the screen goes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {StreamStartTest.Bridge.class, com.limelight.shadows.ShadowGameManager.class})
public class StreamStartTest {
    @Implements(value = MoonBridge.class, isInAndroidSdk = false)
    public static class Bridge extends com.limelight.shadows.ShadowMoonBridge {
        @Implementation
        protected static int testClientConnectivity(String host, int port, int flags) {
            return 0;
        }

        @Implementation
        protected static String stringifyPortFlags(int flags, String separator) {
            return "TCP 47984";
        }
    }

    /** This device has no video decoders, and without one nothing starts. */
    @Implements(value = com.limelight.binding.video.MediaCodecDecoderRenderer.class, isInAndroidSdk = false)
    public static class Decoder {
        @Implementation
        protected boolean isAvcSupported() {
            return true;
        }
    }

    private static final int PORTS = 3;
    private Game game;
    private final SpinnerDialog spinner = mock(SpinnerDialog.class);

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        // Not started, but it needs a window for its errors
        game = Robolectric.buildActivity(Game.class).get();
        game.setTheme(R.style.StreamTheme);
        ReflectionHelpers.setField(game, "prefConfig", PreferenceConfiguration.readPreferences(game));
        ReflectionHelpers.setField(game, "streamContainer", mock(StreamContainer.class));
        ReflectionHelpers.setField(game, "spinner", spinner);
        ReflectionHelpers.setField(game, "app", new NvApp("app", null, 5, false));
        ReflectionHelpers.setField(game, "appName", "Star Courier");
        ShadowToast.reset();
    }

    private String error() {
        ShadowLooper.idleMainLooper();
        assertTrue(ShadowDialog.getLatestDialog().isShowing());
        return ((TextView) ShadowDialog.getLatestDialog().findViewById(R.id.op_message_text)).getText().toString();
    }

    /** NvConnection tries five times. */
    @Test
    public void silentPc_isToldOnce_atTheEnd_inPlainWords() {
        for (int i = 0; i < 4; i++) {
            game.onError(new SocketTimeoutException("failed to connect to /10.0.0.2 (port 47989) after 5000ms"));
            assertTrue(game.stageFailed("Star Courier", PORTS, 0));
        }
        ShadowLooper.idleMainLooper();
        assertEquals("Nothing on top of the progress", 0, ShadowToast.shownToastCount());
        game.onError(new SocketTimeoutException("failed to connect to /10.0.0.2 (port 47989) after 5000ms"));
        assertFalse(game.stageFailed("Star Courier", PORTS, -408));
        String text = error();
        assertTrue(text, text.contains("The PC didn’t answer in time."));
        assertFalse(text, text.contains("10.0.0.2"));
        assertEquals(0, ShadowToast.shownToastCount());
    }

    @Test
    public void problem_isPartOfTheError_andOneThatIsOverIsNot() {
        game.onProblem(StreamProblem.OTHER_DEVICE);
        game.stageFailed("Star Courier", 0, 0);
        assertTrue(error(), error().contains("Another device started this game."));

        setUp();
        game.onError(new SocketTimeoutException("x"));
        game.stageComplete("Star Courier");
        game.stageFailed("control stream establishment", 0, 5);
        assertFalse(error(), error().contains("in time"));
        assertEquals(0, ShadowToast.shownToastCount());
    }

    /** What the PC doesn't allow is said once, and precisely. */
    @Test
    public void refusal_isNotToldTwice() {
        game.onError(new HostHttpResponseException(403, "Forbidden"));
        game.stageFailed("Star Courier", 0, 403);
        String text = error();
        assertFalse(text, text.contains("Forbidden"));
        assertTrue(text, text.contains(game.getString(R.string.screens_error_not_allowed)));
        assertFalse(text, text.contains(game.getString(R.string.error_msg_permission_denied)));
    }

    /** The stream starts. Each try finds it out again. */
    @Test
    public void warning_isToldOnce_unlessTheUserWantsNone() {
        for (int i = 0; i < 3; i++) {
            game.onProblem(StreamProblem.NO_HDR);
        }
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals("The PC’s graphics card can’t stream HDR. The stream starts without HDR.", ShadowToast.getTextOfLatestToast());

        setUp();
        ReflectionHelpers.<PreferenceConfiguration>getField(game, "prefConfig").disableWarnings = true;
        game.onProblem(StreamProblem.NO_HDR);
        ShadowLooper.idleMainLooper();
        assertEquals(0, ShadowToast.shownToastCount());
    }

    /** A shortcut may know only a number. The game may run already or not, so the words have to fit both. */
    @Test
    public void gameWithoutAName_isTheGame_notApp() {
        game.stageStarting("Star Courier");
        verify(spinner).setMessage("Starting Star Courier…");
        ReflectionHelpers.setField(game, "appName", null);
        game.stageStarting("app");
        verify(spinner).setMessage("Opening the game…");
        game.stageFailed("app", 0, 0);
        assertTrue(error(), error().contains("Opening the game"));
    }

    // The screen that a stream on another display leaves behind

    private void fail(boolean setting, boolean onExternalDisplay) {
        setUp();
        ReflectionHelpers.<PreferenceConfiguration>getField(game, "prefConfig").enableFullExDisplay = setting;
        ReflectionHelpers.setField(game, "onExternelDisplay", onExternalDisplay);
        game.stageFailed("Star Courier", 0, 5);
        error();
    }

    @Test
    public void error_staysOnThisScreen_untilItIsRead() {
        fail(true, false);
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        assertFalse(game.isFinishing());
        ShadowDialog.getLatestDialog().onBackPressed();
        assertTrue(game.isFinishing());
    }

    @Test
    public void error_onTheOtherDisplay_canBeRead_thenItGoesByItself() {
        fail(true, true);
        ShadowLooper.idleMainLooper(9, TimeUnit.SECONDS);
        assertFalse(game.isFinishing());
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        assertTrue(game.isFinishing());

        fail(true, true);
        ShadowDialog.getLatestDialog().onBackPressed();
        assertTrue(game.isFinishing());

        fail(false, true);
        ShadowLooper.idleMainLooper(60, TimeUnit.SECONDS);
        assertFalse(game.isFinishing());
    }

    /** From the question on home to the connection: without this every "Quit and start" would be turned down. */
    @Test
    public void agreement_reachesTheConnection() {
        android.content.Intent intent = new android.content.Intent(ApplicationProvider.getApplicationContext(), Game.class)
                .putExtra(Game.EXTRA_HOST, "127.0.0.1").putExtra(Game.EXTRA_PORT, 1).putExtra(Game.EXTRA_APP_NAME, "Star Courier")
                .putExtra(Game.EXTRA_APP_ID, 5).putExtra(Game.EXTRA_UNIQUEID, "0123456789ABCDEF").putExtra(Game.EXTRA_AGREED_TO_QUIT, 7);
        Game started = Robolectric.buildActivity(Game.class, intent).create().get();
        NvConnection conn = ReflectionHelpers.getField(started, "conn");
        assertEquals(7, (int) ReflectionHelpers.<Integer>getField(conn, "agreedToQuit"));
    }

    /** Not by "Sound on the PC too", which used to turn them on. */
    @Test
    @Config(shadows = Decoder.class)
    public void soundEffects_followTheirOwnSetting() {
        for (boolean effects : new boolean[]{true, false}) {
            androidx.preference.PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext()).edit()
                    .putBoolean("checkbox_enable_audiofx", effects).putBoolean("checkbox_host_audio", !effects).commit();
            android.content.Intent intent = new android.content.Intent(ApplicationProvider.getApplicationContext(), Game.class)
                    .putExtra(Game.EXTRA_HOST, "127.0.0.1").putExtra(Game.EXTRA_PORT, 1).putExtra(Game.EXTRA_APP_NAME, "Star Courier")
                    .putExtra(Game.EXTRA_APP_ID, 5).putExtra(Game.EXTRA_UNIQUEID, "0123456789ABCDEF");
            Game started = Robolectric.buildActivity(Game.class, intent).create().get();
            PreferenceConfiguration config = ReflectionHelpers.getField(started, "prefConfig");
            assertEquals(effects, config.enableAudioFx);
            assertEquals(!effects, config.playHostAudio);
            NvConnection conn = mock(NvConnection.class);
            ReflectionHelpers.setField(started, "conn", conn);
            ReflectionHelpers.setField(started, "attemptedConnection", false);
            Runnable surfaceIsReady = ReflectionHelpers.getField(ReflectionHelpers.getField(started, "streamContainer"), "onSurfaceAvailable");
            surfaceIsReady.run();

            org.mockito.ArgumentCaptor<AudioRenderer> renderer = org.mockito.ArgumentCaptor.forClass(AudioRenderer.class);
            verify(conn).start(renderer.capture(), any(), any());
            Object android = ReflectionHelpers.getField(renderer.getValue(), "fallback");
            assertEquals(effects, (boolean) ReflectionHelpers.<Boolean>getField(android, "enableAudioFx"));
        }
    }

    // What the connection reports

    private NvConnectionListener listen(MockResponse answer) throws Exception {
        NvConnectionListener listener = mock(NvConnectionListener.class);
        java.util.concurrent.CountDownLatch failed = new java.util.concurrent.CountDownLatch(1);
        when(listener.stageFailed(any(), anyInt(), anyInt())).thenAnswer(call -> {
            failed.countDown();
            return false;
        });
        try (MockWebServer pc = new MockWebServer()) {
            pc.enqueue(answer);
            pc.start();
            StreamConfiguration config = new StreamConfiguration.Builder().setApp(new NvApp("Star Courier", null, 5, false)).build();
            new NvConnection(ApplicationProvider.getApplicationContext(), new ComputerDetails.AddressTuple("127.0.0.1", pc.getPort()), 0,
                    "0123456789ABCDEF", config, PlatformBinding.getCryptoProvider(game), null)
                    .start(mock(AudioRenderer.class), mock(VideoDecoderRenderer.class), listener);
            assertTrue(failed.await(20, TimeUnit.SECONDS));
        }
        return listener;
    }

    @Test
    public void connection_reportsTheReason_beforeTheFailure() throws Exception {
        NvConnectionListener listener = listen(new MockResponse().setBody(
                "<root status_code=\"200\"><appversion>7.1.431.0</appversion><hostname>PC</hostname><uniqueid>1</uniqueid><GfeVersion>3.23</GfeVersion><PairStatus>0</PairStatus><currentgame>0</currentgame><state>SUNSHINE_SERVER_FREE</state></root>"));
        InOrder order = Mockito.inOrder(listener);
        order.verify(listener).onProblem(StreamProblem.NOT_PAIRED);
        order.verify(listener).stageFailed("Star Courier", 0, 0);

        listener = listen(new MockResponse().setResponseCode(503));
        order = Mockito.inOrder(listener);
        order.verify(listener).onError(any(HostHttpResponseException.class));
        order.verify(listener).stageFailed("Star Courier", 0, 503);
    }
}
