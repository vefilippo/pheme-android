package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/** What the user reads while a stream starts, and how long its end may take. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class StreamWordsTest {
    /** All of Connection.c, and names of games that look like one. */
    @Test
    public void everyStep_isInPlainWords() {
        Context context = ApplicationProvider.getApplicationContext();
        String[][] steps = {
                {"platform initialization", "Setting up the stream with the PC…"}, {"name resolution", "Finding the PC…"},
                {"audio stream initialization", "Preparing the sound…"}, {"RTSP handshake", "Setting up the stream with the PC…"},
                {"control stream initialization", "Preparing the controls…"}, {"video stream initialization", "Preparing the picture…"},
                {"input stream initialization", "Preparing the controls…"}, {"control stream establishment", "Preparing the controls…"},
                {"video stream establishment", "Preparing the picture…"}, {"audio stream establishment", "Preparing the sound…"},
                {"input stream establishment", "Preparing the controls…"}, {"microphone stream initialization", "Preparing the sound…"},
                {"Star Courier", "Starting Star Courier…"}, {"video", "Starting video…"},
        };
        for (String[] step : steps) {
            assertEquals(step[1], StreamStages.describe(context, step[0]));
        }
        assertEquals("Preparing the picture", StreamStages.asPart(StreamStages.describe(context, "video stream initialization")));
    }

    /** The user is told once, at the end, so each reason has to be a sentence of its own. */
    @Test
    public void everyProblem_isASentence_inBothLanguages() {
        for (String language : new String[]{"en", "it"}) {
            org.robolectric.RuntimeEnvironment.setQualifiers(language);
            Context context = ApplicationProvider.getApplicationContext();
            for (com.limelight.nvstream.StreamProblem problem : com.limelight.nvstream.StreamProblem.values()) {
                String text = StreamStages.explain(context, problem);
                assertTrue(problem + ": " + text, text.matches("(?s)\\p{Lu}.{15,}\\."));
            }
        }
        Context italian = ApplicationProvider.getApplicationContext();
        assertEquals("La scheda grafica del PC non trasmette in HDR. Lo streaming parte senza HDR.",
                StreamStages.explain(italian, com.limelight.nvstream.StreamProblem.NO_HDR));
    }

    @Test
    public void end_isWaitedFor_unlessThereIsAHurry() throws Exception {
        StreamEnd quick = new StreamEnd();
        quick.hurry();
        assertTrue(quick.stop(() -> { }, 5000));

        CountDownLatch ends = new CountDownLatch(1);
        AtomicBoolean ended = new AtomicBoolean();
        boolean[] result = new boolean[1];
        StreamEnd end = new StreamEnd();
        Thread waiting = new Thread(() -> result[0] = end.stop(() -> {
            try {
                ends.await();
            } catch (InterruptedException ignored) {}
            ended.set(true);
        }, 100));
        waiting.start();
        Thread.sleep(600);
        // Nothing waits for it, so it can take its time. It must not wake up meanwhile: it may never end.
        for (int i = 0; i < 20; i++) {
            assertEquals(Thread.State.WAITING, waiting.getState());
            Thread.sleep(5);
        }
        // The user quits the game while the stream is ending
        end.hurry();
        waiting.join(5000);
        assertFalse(waiting.isAlive());
        assertFalse(result[0]);
        assertFalse(ended.get());
        ends.countDown();
    }

    /** A connection can come up just after the stream was stopped, and has to be stopped too. */
    @Test
    public void secondEnd_isWaitedForLikeTheFirst() {
        StreamEnd end = new StreamEnd();
        assertTrue(end.stop(() -> { }, 5000));
        CountDownLatch ends = new CountDownLatch(1);
        end.hurry();
        assertFalse("The first one's end was taken for it", end.stop(() -> {
            try {
                ends.await();
            } catch (InterruptedException ignored) {}
        }, 100));
        ends.countDown();
    }

    @Test
    public void end_withAHurryFromTheStart_isWaitedForUpToTheLimit() {
        CountDownLatch ends = new CountDownLatch(1);
        StreamEnd end = new StreamEnd();
        end.hurry();
        long start = System.nanoTime();
        assertFalse(end.stop(() -> {
            try {
                ends.await();
            } catch (InterruptedException ignored) {}
        }, 300));
        assertTrue(System.nanoTime() - start >= 290_000_000L);
        ends.countDown();
    }
}
