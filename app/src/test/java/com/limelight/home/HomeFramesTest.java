package com.limelight.home;

import static com.limelight.home.HomeBench.games;
import static com.limelight.home.HomeBench.pc;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.FrameCounter;
import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** What a press of an arrow costs on a TV. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class HomeFramesTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private static final int UP = KeyEvent.KEYCODE_DPAD_UP, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    private static final int LEFT = KeyEvent.KEYCODE_DPAD_LEFT, RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT;

    /** For a computer that is very busy. */
    private static final int LIMIT_S = 60;

    private HomeBench home;
    private FrameCounter counter;
    private int coversAskedFor;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        home = new HomeBench();
        String[] names = new String[60];
        for (int i = 0; i < names.length; i++) {
            names[i] = "Game " + (i + 1);
        }
        writeCovers(names.length);
        for (int i = 1; i <= 5; i++) {
            home.save(pc("pc" + i, "PC " + i)).rawAppList = games(names);
        }
        home.app.getSharedPreferences("Home", 0).edit().putString("last_console", "pc1").commit();
        home.open();
        rest();

        counter = new FrameCounter(home.activity.getWindow().getDecorView());
    }

    /** As the PC sent them before. */
    private void writeCovers(int count) {
        File folder = new File(home.app.getCacheDir(), "boxart/pc1");
        assertTrue(folder.isDirectory() || folder.mkdirs());
        Bitmap cover = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888);
        for (int id = 1; id <= count; id++) {
            try (FileOutputStream file = new FileOutputStream(new File(folder, id + ".png"))) {
                cover.compress(Bitmap.CompressFormat.PNG, 100, file);
            } catch (IOException e) {
                throw new AssertionError(e);
            }
        }
    }

    @After
    public void tearDown() {
        home.controller.pause().stop().destroy();
    }

    /** Until every cover that was asked for has come and faded in. How long that takes is up to the computer. */
    private void rest() {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(LIMIT_S);
        int waiting;
        do {
            assertTrue("Covers are still loading", System.nanoTime() < end);
            try (CoverStop stop = new CoverStop()) {
                // What has loaded is shown now. That can ask for more.
                ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
                waiting = stop.waiting();
            }
        } while (waiting > 0);
    }

    /** While it is open no cover loads. Once it is made, those asked for before have loaded, and only have to be shown. */
    private final class CoverStop implements AutoCloseable {
        private final List<ThreadPoolExecutor> loads = new ArrayList<>();
        private final CountDownLatch open = new CountDownLatch(1);

        CoverStop() {
            Object loader = ReflectionHelpers.getField(home.page().getAdapter(), "loader");
            assertNotNull("The games aren't there", loader);
            for (String name : new String[]{"foregroundExecutor", "networkExecutor"}) {
                loads.add(ReflectionHelpers.getField(loader, name));
            }
            // They come after the loads that wait already. When all threads are in here, nothing else is.
            int threads = 0;
            for (ThreadPoolExecutor load : loads) {
                threads += load.getMaximumPoolSize();
            }
            CountDownLatch stopped = new CountDownLatch(threads);
            for (ThreadPoolExecutor load : loads) {
                for (int i = 0; i < load.getMaximumPoolSize(); i++) {
                    load.execute(() -> {
                        stopped.countDown();
                        try {
                            open.await();
                        } catch (InterruptedException ignored) {
                            // Home was closed
                        }
                    });
                }
            }
            try {
                assertTrue("Covers are still loading", stopped.await(LIMIT_S, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }

        int waiting() {
            int waiting = 0;
            for (ThreadPoolExecutor load : loads) {
                waiting += load.getQueue().size();
            }
            return waiting;
        }

        @Override
        public void close() {
            open.countDown();
        }
    }

    private void assertCheap(int key, String then) {
        // A cover that comes draws frames of its own
        try (CoverStop stop = new CoverStop()) {
            counter.reset();
            home.press(key);
            assertEquals(then, home.focused());
            assertEquals("Layout passes on the way to " + then, 0, counter.layouts);
            assertEquals("Frames on the way to " + then, 1, counter.frames);
            coversAskedFor += stop.waiting();
        }
        // Covers of the next row may come now
        rest();
        assertEquals("Layout passes after " + then, 0, counter.layouts);
    }

    @Test
    public void eachPress_drawsOneFrame_andLaysNothingOut() {
        assertNotNull(art(0).getDrawable());
        assertTrue("The covers aren't there", hasCover(0) && hasCover(11));
        assertCheap(RIGHT, "pc PC 2");
        assertCheap(RIGHT, "pc PC 3");
        // The row scrolls
        assertCheap(RIGHT, "pc PC 4");
        assertCheap(LEFT, "pc PC 3");
        assertCheap(UP, "button Add a console");
        assertCheap(UP, "button Settings");
        assertCheap(DOWN, "button Add a console");
        assertCheap(DOWN, "pc PC 1");
        assertCheap(DOWN, "game Game 1");
        assertCheap(RIGHT, "game Game 2");
        assertCheap(LEFT, "game Game 1");
        // The page scrolls, and new covers come
        for (int row = 1; row < 10; row++) {
            assertCheap(DOWN, "game Game " + (6 * row + 1));
        }
        assertTrue("The covers aren't there", hasCover(54) && hasCover(59));
        assertTrue("No press brought new covers", coversAskedFor > 0);
        for (int row = 8; row >= 0; row--) {
            assertCheap(UP, "game Game " + (6 * row + 1));
        }
        assertCheap(UP, "pc PC 1");
    }

    /** At the end of a path nothing is drawn at all. */
    @Test
    public void pressThatLeadsNowhere_drawsNothing() {
        home.press(DOWN);
        rest();
        counter.reset();
        home.press(LEFT);
        assertEquals("game Game 1", home.focused());
        assertEquals(0, counter.layouts + counter.frames);
    }

    @Test
    public void withNothingToDo_nothingIsDrawn() {
        counter.reset();
        rest();
        assertEquals(0, counter.layouts + counter.frames);
    }

    /** PCs answer every few seconds. */
    @Test
    public void answerWithNothingNew_drawsNothing() {
        home.press(DOWN);
        home.report(home.saved.get("pc1"));
        rest();
        counter.reset();
        home.report(home.saved.get("pc1"));
        home.report(home.saved.get("pc2"));
        assertEquals("layout passes", 0, counter.layouts);
        assertEquals("frames", 0, counter.frames);
    }

    private ImageView art(int index) {
        return home.cover(index).findViewById(R.id.op_game_art);
    }

    private boolean hasCover(int index) {
        return art(index).getVisibility() == View.VISIBLE && art(index).getDrawable().getIntrinsicWidth() > 1;
    }
}
