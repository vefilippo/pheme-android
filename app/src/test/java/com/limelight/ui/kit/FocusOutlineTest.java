package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.limelight.FrameCounter;
import com.limelight.R;
import com.limelight.TestLogSuppressor;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/** An outlined view that gets another size, as a list does with one it uses again, is drawn once and not twice. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class FocusOutlineTest {
    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    private void assertOneFrameForAnotherSize(int background, int outline) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        View view = new View(activity);
        view.setBackgroundResource(background);
        FocusOutline.apply(view, outline);
        FrameLayout page = new FrameLayout(activity);
        page.addView(view, new FrameLayout.LayoutParams(255, 338));
        activity.setContentView(page);
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        FrameCounter counter = new FrameCounter(activity.getWindow().getDecorView());

        view.setLayoutParams(new FrameLayout.LayoutParams(254, 400));
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
        assertEquals(1, counter.layouts);
        assertEquals(1, counter.frames);
        assertEquals(new Rect(0, 0, 254, 400), view.getBackground().getBounds());
        assertEquals(new Rect(0, 0, 254, 400), view.getForeground().getBounds());
    }

    @Test
    public void consoleCard() {
        assertOneFrameForAnotherSize(R.drawable.op_card, R.drawable.op_focus_card);
    }

    @Test
    public void pill() {
        assertOneFrameForAnotherSize(R.drawable.op_pill, R.drawable.op_focus_pill);
    }

    @Test
    public void tile() {
        assertOneFrameForAnotherSize(R.drawable.op_tile, R.drawable.op_focus_control);
    }

    @Test
    public void row() {
        assertOneFrameForAnotherSize(R.drawable.op_sheet_item, R.drawable.op_focus_control);
    }
}
