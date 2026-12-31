package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** The engine with its real worker and transcription threads, driven by a test clock. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class VoiceTypingEngineThreadedTest {
    private static final int CHUNK = 1920;

    /** Finds the server (after {@link #release} when {@link #block} is set); every transcription answers HTTP 503. */
    private static final class Server implements VoiceTypingEngine.Transcriber,
            VoiceTypingEngine.ServerFinder {
        final AtomicInteger finds = new AtomicInteger();
        final AtomicInteger transcriptions = new AtomicInteger();
        final CountDownLatch release = new CountDownLatch(1);
        volatile boolean block;
        volatile boolean found;

        @Override public void findServer() throws IOException {
            finds.incrementAndGet();
            if (block) {
                try {
                    release.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new IOException("stopped");
                }
            }
            found = true;
        }

        @Override public boolean hasServer() {
            return found;
        }

        @Override public String searchNote() {
            return "Searching on pc";
        }

        @Override public TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt)
                throws IOException {
            transcriptions.incrementAndGet();
            throw new IOException("HTTP 503");
        }
    }

    private volatile long now = 1_000_000;
    private final Server server = new Server();
    private VoiceTypingState state;
    private VoiceTypingEngine engine;

    @Before public void setUp() {
        SharedPreferences prefs = ((Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_voice_engine_threaded", 0);
        prefs.edit().clear().commit();
        state = new VoiceTypingState(prefs);
        state.setEnabled(true);
        DictationMachine.Output overlay = new DictationMachine.Output() {
            @Override public void showOverlay(OverlayState s) { }
            @Override public void send(String text) { }
        };
        engine = new VoiceTypingEngine(new EnergySpeechDetector(), server, actions -> true, state,
                overlay, () -> now);
    }

    @After public void tearDown() {
        engine.stop();
    }

    private static void waitFor(BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 60_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > end) throw new AssertionError("timed out");
            Thread.sleep(10);
        }
    }

    @Test public void serverIsFoundOnceAtStartWithoutAudio() throws Exception {
        engine.start();
        waitFor(() -> server.finds.get() == 1);
        Thread.sleep(300);
        assertEquals(1, server.finds.get());
        waitFor(() -> state.status() == VoiceTypingState.Status.LISTENING && state.detail().isEmpty());
    }

    @Test public void searchNoteIsShownWhileSearching() throws Exception {
        server.block = true;
        engine.start();
        waitFor(() -> "Searching on pc".equals(state.detail()));
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
        server.release.countDown();
        waitFor(() -> state.detail().isEmpty());
    }

    @Test public void httpErrorDoesNotSearchAgain() throws Exception {
        engine.start();
        waitFor(() -> server.finds.get() == 1);
        short[] loud = new short[CHUNK];
        Arrays.fill(loud, (short) 3000);
        short[] silence = new short[CHUNK];
        for (int t = 0; t < 600; t += 40) {
            now += 40;
            engine.tap().onPcm(loud, CHUNK);
        }
        for (int t = 0; t < 1000; t += 40) {
            now += 40;
            engine.tap().onPcm(silence, CHUNK);
        }
        waitFor(() -> server.transcriptions.get() == 1);
        waitFor(() -> state.status() == VoiceTypingState.Status.SERVER_PROBLEM);
        now += 60_000; // far past any backoff: a pending search would run within 1 s
        Thread.sleep(1500);
        assertEquals(1, server.finds.get());
        assertTrue(server.hasServer());
    }
}
