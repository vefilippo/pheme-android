package com.limelight.computers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

import android.content.ComponentName;
import android.os.SystemClock;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.discovery.DiscoveryService;
import com.limelight.nvstream.http.ComputerDetails;

import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import java.time.Duration;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/** What the home screen goes by to tell an answer of the PC from what was known before. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class})
public class PollTimeTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Test
    public void aPollSaysWhenItWasSent_notWhenItWasAnswered() throws Exception {
        Shadows.shadowOf((android.app.Application) ApplicationProvider.getApplicationContext()).setComponentNameAndServiceForBindService(
                new ComponentName("com.limelight", DiscoveryService.class.getName()), mock(DiscoveryService.DiscoveryBinder.class));
        ComputerManagerService service = Robolectric.buildService(ComputerManagerService.class).create().get();
        try (MockWebServer server = new MockWebServer()) {
            server.setDispatcher(new Dispatcher() {
                @Override
                public MockResponse dispatch(RecordedRequest request) {
                    ShadowSystemClock.advanceBy(Duration.ofMillis(700));
                    return new MockResponse().setBody("<root status_code=\"200\"><hostname>PC</hostname><uniqueid>a</uniqueid>"
                            + "<appversion>7.1.431.0</appversion><state>SUNSHINE_SERVER_BUSY</state><currentgame>4</currentgame>"
                            + "<PairStatus>1</PairStatus><HttpsPort>1</HttpsPort></root>");
                }
            });
            server.start();
            ComputerDetails pc = new ComputerDetails();
            pc.manualAddress = new ComputerDetails.AddressTuple("127.0.0.1", server.getPort());
            long before = SystemClock.elapsedRealtime();
            assertTrue(service.addComputerBlocking(pc));
            assertEquals(4, pc.runningGameId);
            // It asks twice
            assertEquals(2, server.getRequestCount());
            assertEquals(before + 700, pc.polledAtMs);
            assertEquals(before + 700, new ComputerDetails(pc).polledAtMs);
        }
    }
}
