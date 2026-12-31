package com.limelight.phonekeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.view.View;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.ui.kit.Fit;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class PairPhoneDialogTest {
    private static final String URL = "http://192.168.178.35:47900/pair/0123456789abcdef";

    private ActivityController<Activity> controller;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    private Activity open() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(Activity.class);
        controller.get().setTheme(R.style.StreamTheme);
        return controller.setup().get();
    }

    @Test
    public void qrRendersSquareBitmap() {
        Bitmap b = PairPhoneDialog.renderQr("http://192.168.178.35:47900/pair/abc", 600);
        assertEquals(600, b.getWidth());
        assertEquals(600, b.getHeight());
    }

    /** A code with a corner missing can't be scanned, and nobody scrolls for it. */
    @Test
    public void wholeCode_isOnEveryScreen_largeEnough() {
        for (String screen : Fit.SCREENS) {
            for (float font : Fit.FONTS) {
                Fit.screen(screen, "it", font);
                Activity activity = open();
                PairPhoneDialog.Window window = new PairPhoneDialog.Window(activity, URL, false);
                window.show();
                String what = "QR " + screen + " x" + font;
                Fit.check(what, window);
                View code = window.findViewById(R.id.op_pair_qr);
                Rect seen = new Rect();
                assertTrue(code.getGlobalVisibleRect(seen));
                assertEquals(what, code.getWidth(), seen.width());
                assertEquals(what, code.getHeight(), seen.height());
                assertEquals(what, code.getWidth(), code.getHeight());
                float dp = code.getWidth() / activity.getResources().getDisplayMetrics().density;
                assertTrue(what + " is only " + dp, dp >= 150);
                if (screen.contains("television")) {
                    assertEquals(280, dp, 1);
                }
                window.dismiss();
                new PairPhoneDialog.Window(activity, null, true).show();
            }
        }
    }

    /** Some screens aren't made again when the phone turns, so the window has to notice. */
    @Test
    public void whenThePhoneTurns_theWindowIsLaidOutAgain() {
        Fit.screen(Fit.SCREENS[1], "it", 1.3f);
        Activity activity = open();
        PairPhoneDialog.Window window = new PairPhoneDialog.Window(activity, URL, false);
        window.show();
        ShadowLooper.idleMainLooper();
        android.widget.LinearLayout content = window.findViewById(R.id.op_pair_content);
        for (int screen : new int[]{2, 1}) {
            Fit.screen(Fit.SCREENS[screen], "it", 1.3f);
            window.getWindow().getDecorView().dispatchConfigurationChanged(activity.getApplication().getResources().getConfiguration());
            assertEquals(screen == 2 ? android.widget.LinearLayout.HORIZONTAL : android.widget.LinearLayout.VERTICAL, content.getOrientation());
            View texts = window.findViewById(R.id.op_pair_scroller);
            assertEquals(screen == 2 ? 0 : android.view.ViewGroup.LayoutParams.MATCH_PARENT, texts.getLayoutParams().width);
        }
    }

    @Test
    public void whenPaired_theCodeGoes_andBackCloses() {
        PairPhoneDialog.Window window = new PairPhoneDialog.Window(open(), URL, false);
        window.show();
        ShadowLooper.idleMainLooper();
        assertSame(window.findViewById(R.id.op_pair_ok), window.getCurrentFocus());
        window.showPaired();
        assertEquals(View.GONE, window.findViewById(R.id.op_pair_qr).getVisibility());
        assertEquals("Phone paired. You can close this.", ((TextView) window.findViewById(R.id.op_pair_status)).getText().toString());
        window.onBackPressed();
        assertFalse(window.isShowing());
    }

    /** Whatever closes the window, the code must not go on letting phones in. */
    @Test
    public void pairingEnds_withTheWindow_orItsScreen() {
        Activity activity = open();
        PhoneKeyboardService service = PhoneKeyboardService.get(activity);
        PairPhoneDialog.show(activity);
        ShadowLooper.idleMainLooper();
        controller.pause().stop().destroy();
        assertFalse(service.isRunning());

        activity = open();
        activity.finish();
        PairPhoneDialog.show(activity);
        assertFalse(service.isRunning());
    }
}
