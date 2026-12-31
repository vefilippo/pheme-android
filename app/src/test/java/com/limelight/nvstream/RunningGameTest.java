package com.limelight.nvstream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;
import com.limelight.binding.PlatformBinding;
import com.limelight.home.QuittingPc;
import com.limelight.nvstream.av.audio.AudioRenderer;
import com.limelight.nvstream.av.video.VideoDecoderRenderer;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.shadows.ShadowMoonBridge;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** What the PC is told when a stream starts while a game runs. Quitting that one loses its progress. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = {RunningGameTest.Bridge.class})
public class RunningGameTest {
    @Implements(value = MoonBridge.class, isInAndroidSdk = false)
    public static class Bridge extends ShadowMoonBridge {
        @Implementation
        protected static String getLaunchUrlQueryParameters() {
            return "";
        }
    }

    private static final int GAME = 5, OTHER = 7, THIRD = 9;
    private static final String UUID = "11111111-2222-3333-4444-555555555555";
    private static final List<String> NOTHING = Collections.emptyList(), RESUME = Collections.singletonList("resume"),
            LAUNCH = Collections.singletonList("launch"), REPLACE = Arrays.asList("cancel", "launch");

    private NvConnectionListener listener;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    /** @return what the PC was told */
    private List<String> start(NvApp app, int running, String runningUuid, int agreedToQuit) throws Exception {
        listener = mock(NvConnectionListener.class);
        CountDownLatch over = new CountDownLatch(1);
        doAnswer(call -> {
            over.countDown();
            return null;
        }).when(listener).stageComplete(any());
        when(listener.stageFailed(any(), anyInt(), anyInt())).thenAnswer(call -> {
            over.countDown();
            return false;
        });
        try (QuittingPc pc = new QuittingPc(running)) {
            pc.finishQuitting();
            pc.more = runningUuid == null ? "" : "<currentgameuuid>" + runningUuid + "</currentgameuuid>";
            ComputerDetails details = new ComputerDetails();
            pc.describe(details);
            NvConnection conn = new NvConnection(ApplicationProvider.getApplicationContext(), details.activeAddress, details.httpsPort,
                    "0123456789ABCDEF", new StreamConfiguration.Builder().setApp(app).setRemoteConfiguration(StreamConfiguration.STREAM_CFG_LOCAL)
                            .setAudioConfiguration(new MoonBridge.AudioConfiguration(2, 3)).build(),
                    PlatformBinding.getCryptoProvider(ApplicationProvider.getApplicationContext()), details.serverCert);
            conn.setAgreedToQuit(agreedToQuit);
            conn.start(mock(AudioRenderer.class), mock(VideoDecoderRenderer.class), listener);
            assertTrue(over.await(20, TimeUnit.SECONDS));
            verify(listener, never()).onError(any());
            return pc.orders;
        }
    }

    private static NvApp game(String uuid) {
        return new NvApp("Star Courier", uuid, GAME, false);
    }

    @Test
    public void sameGame_isResumed() throws Exception {
        for (String uuid : new String[]{null, ""}) {
            assertEquals(RESUME, start(game(uuid), GAME, null, 0));
        }
        // Apollo: the UUID is enough
        assertEquals(RESUME, start(new NvApp(null, UUID, -1, false), GAME, UUID, 0));
        assertEquals(LAUNCH, start(game(null), 0, null, 0));
    }

    @Test
    public void otherGame_thatTheUserAgreedToQuit_isReplaced() throws Exception {
        for (String uuid : new String[]{null, "", UUID}) {
            assertEquals("UUID " + uuid, REPLACE, start(game(uuid), OTHER, null, OTHER));
        }
        assertEquals(REPLACE, start(game(UUID), OTHER, "another", OTHER));
    }

    /** It can have begun after the user chose, or after the user agreed to quit yet another one. */
    @Test
    public void otherGame_thatTheUserDoesntKnowOf_staysAndIsNotResumed() throws Exception {
        for (String uuid : new String[]{null, UUID}) {
            for (int agreed : new int[]{0, THIRD}) {
                assertEquals(NOTHING, start(game(uuid), OTHER, null, agreed));
                verify(listener).onProblem(StreamProblem.ANOTHER_GAME);
                assertEquals(NOTHING, start(game(uuid), OTHER, "another", agreed));
            }
        }
    }

    @Test
    public void inputOnly_neverQuits() throws Exception {
        for (int agreed : new int[]{0, OTHER}) {
            for (String running : new String[]{null, "another"}) {
                assertEquals(LAUNCH, start(new NvApp("Input only", NvApp.REMOTE_INPUT_UUID, GAME, false), OTHER, running, agreed));
            }
        }
    }
}
