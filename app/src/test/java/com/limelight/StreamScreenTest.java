package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.TextView;

import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.StreamContainer;
import com.limelight.ui.kit.Fit;
import com.limelight.utils.ExternalDisplayControlActivity;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What lies over the picture of a stream, and the controls on the phone while it is on another display. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class StreamScreenTest {
    private static final int[] TEXTS = {R.id.notificationOverlay, R.id.voiceTypingOverlay, R.id.performanceOverlayBig, R.id.performanceOverlayLite};

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @After
    public void noStream() {
        Game.instance = null;
        ExternalDisplayControlActivity.instance = null;
    }

    @Test
    public void textsOverThePicture_fit_canBeRead_andNeverTakeTheFocus() {
        String statistics = "Risoluzione: 3840x2160 a 59,94 FPS\nDecoder: c2.mtk.hevc.decoder.low_latency\nLatenza media della rete: 12 ms (varianza: 3 ms)\n"
                + "Fotogrammi persi dalla rete: 0,00%\nLatenza media di decodifica: 4,20 ms";
        for (String screen : Fit.SCREENS) {
            for (float font : Fit.FONTS) {
                Fit.screen(screen, "it", font);
                Activity activity = Robolectric.buildActivity(Activity.class).get();
                activity.setTheme(R.style.StreamTheme);
                FrameLayout root = new FrameLayout(activity);
                activity.getLayoutInflater().inflate(R.layout.activity_game, root);
                for (int id : TEXTS) {
                    TextView text = root.findViewById(id);
                    text.setText(id == R.id.performanceOverlayBig ? statistics : id == R.id.performanceOverlayLite
                            ? "Latenza 109 ms / 7 ms, persi 69%, FPS 60" : id == R.id.voiceTypingOverlay ? "🎙 IT · Una frase abbastanza lunga da andare a capo"
                            : activity.getString(R.string.slow_connection_msg));
                    text.setVisibility(View.VISIBLE);
                    assertFalse(text.isFocusable());
                    assertTrue(text.getTextSize() >= 13 * activity.getResources().getDisplayMetrics().scaledDensity - 0.5f);
                    assertEquals(activity.getColor(R.color.op_text), text.getCurrentTextColor());
                }
                activity.setContentView(root);
                int width = activity.getResources().getDisplayMetrics().widthPixels, height = activity.getResources().getDisplayMetrics().heightPixels;
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, width, height);
                for (int id : TEXTS) {
                    TextView text = root.findViewById(id);
                    String what = screen + " x" + font + " " + activity.getResources().getResourceEntryName(id);
                    assertTrue(what, text.getRight() <= width && text.getLeft() >= 0 && text.getBottom() <= height);
                    assertTrue(what + " is cut off", text.getLayout().getHeight() + text.getPaddingTop() + text.getPaddingBottom() <= text.getHeight());
                }
                // Clicking it opens the menu on a touch screen. The arrow keys must not land there.
                TextView lite = root.findViewById(R.id.performanceOverlayLite);
                lite.setOnClickListener(v -> { });
                assertFalse(lite.isFocusable());
            }
        }
    }

    // The controls on the phone

    @Test
    public void controls_whenNoStreamComes_sayIt_andStop() {
        ActivityController<ExternalDisplayControlActivity> controller = Robolectric.buildActivity(ExternalDisplayControlActivity.class,
                new Intent().putExtra(ExternalDisplayControlActivity.EXTRA_LAUNCH_INTENT, new Intent("none")));
        controller.create();
        // The stream calls this one as soon as it runs
        controller.get().toggleZoomMode(false);
        ShadowLooper.idleMainLooper(20, TimeUnit.SECONDS);
        assertTrue(controller.get().isFinishing());
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(controller.get().getString(R.string.screens_display_no_stream), ShadowToast.getTextOfLatestToast());
    }

    /** Android makes it again after the app was closed for memory, maybe hours later. A yes from then doesn't count. */
    @Test
    public void controls_madeAgain_mayQuitNoGame() {
        for (boolean again : new boolean[]{false, true}) {
            Intent stream = new Intent(androidx.test.core.app.ApplicationProvider.getApplicationContext(), Game.class).putExtra(Game.EXTRA_AGREED_TO_QUIT, 7);
            ActivityController<ExternalDisplayControlActivity> controller = Robolectric.buildActivity(ExternalDisplayControlActivity.class,
                    new Intent().putExtra(ExternalDisplayControlActivity.EXTRA_LAUNCH_INTENT, stream));
            controller.create(again ? new android.os.Bundle() : null);
            Intent started = org.robolectric.Shadows.shadowOf(controller.get()).getNextStartedActivity();
            assertEquals(again ? 0 : 7, started.getIntExtra(Game.EXTRA_AGREED_TO_QUIT, 0));
        }
    }

    private static List<ImageButton> buttons(View view) {
        List<ImageButton> found = new ArrayList<>();
        if (view instanceof ImageButton) {
            found.add((ImageButton) view);
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                found.addAll(buttons(((ViewGroup) view).getChildAt(i)));
            }
        }
        return found;
    }

    @Test
    public void controls_haveNames_andShowThatZoomIsOn() {
        Game game = Mockito.spy(Robolectric.buildActivity(Game.class).get());
        ReflectionHelpers.setField(game, "prefConfig", PreferenceConfiguration.readPreferences(game));
        ReflectionHelpers.setField(game, "streamContainer", Mockito.mock(StreamContainer.class));
        Game.instance = game;
        ExternalDisplayControlActivity screen = Robolectric.buildActivity(ExternalDisplayControlActivity.class).create().get();
        List<ImageButton> buttons = buttons(screen.getWindow().getDecorView());
        assertEquals(5, buttons.size());
        for (ImageButton button : buttons) {
            assertNotNull(button.getContentDescription());
        }
        assertEquals("Zoom", buttons.get(0).getContentDescription().toString());
        assertFalse(buttons.get(0).isSelected());
        game.toggleZoomMode();
        assertTrue(buttons.get(0).isSelected());
        screen.finish();
    }

    private static int middleOf(android.graphics.drawable.Drawable background) {
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(100, 100, android.graphics.Bitmap.Config.ARGB_8888);
        background.setBounds(0, 0, 100, 100);
        background.draw(new android.graphics.Canvas(bitmap));
        return bitmap.getPixel(50, 50);
    }

    /** The focus is an amber line. On is a full amber button, so that nobody takes one for the other. */
    @Test
    public void controls_onLooksDifferentFromFocus() {
        Game game = Mockito.mock(Game.class);
        Game.instance = game;
        ExternalDisplayControlActivity screen = Robolectric.buildActivity(ExternalDisplayControlActivity.class).create().get();
        ImageButton zoom = buttons(screen.getWindow().getDecorView()).get(0);
        int amber = screen.getColor(R.color.op_accent), page = screen.getColor(R.color.op_bg), light = screen.getColor(R.color.op_text);
        for (boolean on : new boolean[]{false, true}) {
            zoom.setSelected(on);
            zoom.refreshDrawableState();
            assertEquals(on, middleOf(zoom.getBackground()) == amber);
            assertNotNull(zoom.getImageTintList());
            assertEquals(on ? page : light, zoom.getImageTintList().getColorForState(zoom.getDrawableState(), 0));
        }
        screen.finish();
    }

    /** It is seen before the controls are there. */
    @Test
    public void controls_startOnOurPage() throws Exception {
        android.content.Context app = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        int theme = app.getPackageManager().getActivityInfo(new android.content.ComponentName(app, ExternalDisplayControlActivity.class), 0).getThemeResource();
        android.content.Context context = new android.view.ContextThemeWrapper(app, theme);
        for (int attr : new int[]{android.R.attr.windowBackground, android.R.attr.colorBackground, android.R.attr.statusBarColor, android.R.attr.navigationBarColor}) {
            android.util.TypedValue value = new android.util.TypedValue();
            assertTrue(context.getTheme().resolveAttribute(attr, value, true));
            assertEquals(context.getColor(R.color.op_bg), value.data);
        }
    }
}
