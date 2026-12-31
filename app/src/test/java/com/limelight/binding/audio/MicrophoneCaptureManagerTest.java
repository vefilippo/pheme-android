package com.limelight.binding.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.binding.audio.usb.FakeUsbHeadset;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class MicrophoneCaptureManagerTest {
    private Application app;
    private FakeUsbHeadset headset;
    private MicrophoneCaptureManager manager;

    @Before public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        headset = new FakeUsbHeadset();
        manager = new MicrophoneCaptureManager(app, headset);
    }

    private static short[] samples(int n, short value) {
        short[] s = new short[n];
        java.util.Arrays.fill(s, value);
        return s;
    }

    @Test public void tapReceivesPcmWhenNotStreaming() throws Exception {
        LinkedBlockingQueue<short[]> got = new LinkedBlockingQueue<>();
        manager.setPcmTap((buf, count) -> got.add(java.util.Arrays.copyOf(buf, count)));
        headset.queue(samples(480, (short) 1234));

        assertTrue(manager.startPreview(0, null));
        try {
            assertTrue(manager.isCapturing());
            assertFalse(manager.isStreamingToHost());
            short[] first = got.poll(60, TimeUnit.SECONDS);
            assertTrue("tap got no buffer", first != null && first.length > 0);
            int total = first.length;
            // The resampler may hold back a sample or two
            while (total < 478) {
                short[] more = got.poll(60, TimeUnit.SECONDS);
                assertTrue("only " + total + " samples came", more != null);
                total += more.length;
            }
            assertEquals(480, total, 2);
            assertEquals(1234, first[first.length / 2]);
        } finally {
            manager.stop();
        }
        assertFalse(manager.isCapturing());
    }

    @Test public void throwingTapDoesNotStopCapture() throws Exception {
        CountDownLatch firstCall = new CountDownLatch(1), calls = new CountDownLatch(2);
        manager.setPcmTap((buf, count) -> {
            firstCall.countDown();
            calls.countDown();
            throw new IllegalStateException("tap bug");
        });
        assertTrue(manager.startPreview(0, null));
        try {
            headset.queue(samples(480, (short) 1));
            assertTrue("the tap got no buffer", firstCall.await(60, TimeUnit.SECONDS));
            headset.queue(samples(480, (short) 1));
            assertTrue("capture stopped after the tap threw", calls.await(60, TimeUnit.SECONDS));
            assertTrue(manager.isCapturing());
        } finally {
            manager.stop();
        }
    }

    @Test public void noTapLeavesCaptureRunning() throws Exception {
        headset.queue(samples(480, (short) 1));
        assertTrue(manager.startPreview(0, null));
        try {
            Thread.sleep(100);
            assertTrue(manager.isCapturing());
        } finally {
            manager.stop();
        }
    }
}
