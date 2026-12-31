package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.os.Build;
import android.text.InputType;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;

import androidx.appcompat.app.AppCompatActivity;

import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.preferences.AddComputerManually;
import com.limelight.streammenu.StreamMenuActions;
import com.limelight.streammenu.StreamMenuDialog;
import com.limelight.streammenu.StreamMenuState;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mockito;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Our windows reach under Android's bars, but what is in them doesn't. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w360dp-h800dp-port-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class ScreenMarginsTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private AppCompatActivity activity;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        ActivityController<AppCompatActivity> controller = Robolectric.buildActivity(AppCompatActivity.class);
        activity = controller.get();
        activity.setTheme(R.style.StreamTheme);
        controller.setup();
    }

    private Dialog sheet() {
        return ActionSheet.show(activity, "Star Courier", null, Collections.singletonList(new ActionItem(1, "Resume", false, null)), id -> { }, null);
    }

    private Dialog question() {
        return Question.show(activity, "Quit?", "Unsaved progress is lost.", "Quit", true, () -> { }, null);
    }

    private Dialog streamMenu() {
        StreamMenuActions actions = Mockito.mock(StreamMenuActions.class);
        Mockito.when(actions.state()).thenReturn(new StreamMenuState());
        StreamMenuDialog dialog = new StreamMenuDialog(activity, actions, () -> { });
        dialog.open();
        return dialog;
    }

    private static View outer(Dialog dialog) {
        ShadowLooper.idleMainLooper();
        return ((ViewGroup) dialog.findViewById(android.R.id.content)).getChildAt(0);
    }

    private static void assertPadding(View outer, int left, int top, int right, int bottom) {
        assertEquals("left", left * 2, outer.getPaddingLeft());
        assertEquals("top", top * 2, outer.getPaddingTop());
        assertEquals("right", right * 2, outer.getPaddingRight());
        assertEquals("bottom", bottom * 2, outer.getPaddingBottom());
    }

    private static WindowInsets bars(int left, int top, int right, int bottom, boolean visible) {
        return new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, visible ? top * 2 : 0, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), visible ? Insets.of(left * 2, 0, right * 2, bottom * 2) : Insets.NONE)
                .build();
    }

    private void assertStaysClearOfTheBars(Dialog dialog) {
        View outer = outer(dialog);
        assertPadding(outer, 16, 16, 16, 16);
        outer.dispatchApplyWindowInsets(bars(0, 24, 0, 48, true));
        assertPadding(outer, 16, 40, 16, 64);
        // Turned: the bar is at the side
        outer.dispatchApplyWindowInsets(bars(0, 24, 48, 0, true));
        assertPadding(outer, 16, 40, 64, 16);
        // Hidden, as over the stream
        outer.dispatchApplyWindowInsets(bars(0, 24, 48, 0, false));
        assertPadding(outer, 16, 16, 16, 16);
        dialog.dismiss();
    }

    @Test
    public void sheet_staysClearOfTheBars() {
        assertStaysClearOfTheBars(sheet());
    }

    @Test
    public void question_staysClearOfTheBars() {
        assertStaysClearOfTheBars(question());
    }

    @Test
    public void streamMenu_staysClearOfTheBars() {
        assertStaysClearOfTheBars(streamMenu());
    }

    /** The keyboard reaches down to the bottom of the screen, so the bar's room is part of its own. */
    @Test
    public void inputWindow_staysClearOfTheKeyboard() {
        Dialog dialog = InputWindow.show(activity, "One-time password",
                Collections.singletonList(new InputWindow.Field("Password", InputType.TYPE_CLASS_TEXT, 0)), "Pair", new InputWindow.Answer() {
                    @Override public CharSequence problem(List<String> values) { return null; }
                    @Override public void done(List<String> values) { }
                });
        View outer = outer(dialog);
        outer.dispatchApplyWindowInsets(bars(0, 24, 0, 48, true));
        assertPadding(outer, 16, 40, 16, 64);
        outer.dispatchApplyWindowInsets(new WindowInsets.Builder(bars(0, 24, 0, 48, true))
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 300 * 2)).build());
        // Room is scarce now, so the margin is smaller
        assertPadding(outer, 16, 32, 16, 308);
        // Closed again
        outer.dispatchApplyWindowInsets(bars(0, 24, 0, 48, true));
        assertPadding(outer, 16, 40, 16, 64);
        dialog.dismiss();
    }

    private Dialog window(int which) {
        WindowDialog window = which == 0 ? new MessageWindow(activity, "The stream stopped", "Try again.", "1234", null)
                : which == 1 ? new ProgressWindow(activity, "Starting", "Finding the PC", null)
                : new WindowDialog(activity, R.layout.op_pair_phone, "Type from your phone");
        window.show();
        return window;
    }

    @Test
    public void messages_progress_andPairingAPhone_stayClearOfTheBars() {
        for (int i = 0; i < 3; i++) {
            assertStaysClearOfTheBars(window(i));
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-television-xhdpi")
    public void onATv_messagesKeepTheirMargins() {
        for (int i = 0; i < 3; i++) {
            Dialog dialog = window(i);
            View outer = outer(dialog);
            assertPadding(outer, 48, 27, 48, 27);
            outer.dispatchApplyWindowInsets(bars(0, 0, 0, 0, true));
            assertPadding(outer, 48, 27, 48, 27);
            dialog.dismiss();
        }
    }

    /** Over an activity that knows nothing of it, such as the stream, and with that one's language. */
    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    public void boxThatIsNotInTvMode_getsATvsMargins() {
        shadowOf(activity.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        Configuration italian = new Configuration(activity.getResources().getConfiguration());
        italian.setLocale(new Locale("it"));
        activity.getResources().updateConfiguration(italian, null);
        for (int i = 0; i < 3; i++) {
            Dialog dialog = i == 0 ? sheet() : i == 1 ? question() : streamMenu();
            assertPadding(outer(dialog), 48, 27, 48, 27);
            assertEquals("Avvia", dialog.getContext().getString(R.string.home_start));
            dialog.dismiss();
        }
    }

    @Test
    public void elsewhere_theContextStaysAsItIs() {
        assertSame(activity, Device.withTvLook((Context) activity));
    }

    // Through the whole window, as Android does it: what it makes room for by itself never reaches our view

    private static final int KEYBOARD = 300 * 2, NOTCH = 24 * 2, BAR = 48 * 2;

    /** Insets of a phone with a notch, three buttons at the bottom and the keyboard open or not. */
    private static WindowInsets phone(boolean open) {
        android.graphics.Rect system = new android.graphics.Rect(0, NOTCH, 0, open ? KEYBOARD : BAR);
        android.graphics.Rect stable = new android.graphics.Rect(0, NOTCH, 0, BAR);
        DisplayCutout notch = new DisplayCutout(new android.graphics.Rect(0, NOTCH, 0, 0),
                Collections.singletonList(new android.graphics.Rect(300, 0, 420, NOTCH)));
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return ReflectionHelpers.callConstructor(WindowInsets.class,
                    ClassParameter.from(android.graphics.Rect.class, system), ClassParameter.from(android.graphics.Rect.class, null),
                    ClassParameter.from(android.graphics.Rect.class, stable), ClassParameter.from(boolean.class, false),
                    ClassParameter.from(boolean.class, false), ClassParameter.from(DisplayCutout.class, notch));
        }
        WindowInsets.Builder insets = new WindowInsets.Builder().setDisplayCutout(notch);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return insets.setSystemWindowInsets(Insets.of(system)).setStableInsets(Insets.of(stable))
                    .setTappableElementInsets(Insets.of(stable)).build();
        }
        WindowInsets built = insets.setInsets(WindowInsets.Type.statusBars(), Insets.of(0, NOTCH, 0, 0))
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, BAR))
                .setInsets(WindowInsets.Type.tappableElement(), Insets.of(0, NOTCH, 0, BAR))
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, open ? KEYBOARD : 0)).build();
        // What a window gets that asks to be resized. Android 11 builds them so by itself.
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.R) {
            ReflectionHelpers.setField(built, "mCompatInsetsTypes", WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
        }
        return built;
    }

    /** How far from the bottom of the window our view lets the card go. */
    private static int roomBelow(View decor, View outer, boolean open) {
        ShadowLooper.idleMainLooper();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // Android tells each window this too, whatever became of the insets
            Object attached = ReflectionHelpers.getField(decor, "mAttachInfo");
            ReflectionHelpers.<android.graphics.Rect>getField(attached, "mVisibleInsets").set(0, NOTCH, 0, open ? KEYBOARD : BAR);
        }
        WindowInsets insets = phone(open);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // What the window as a whole was told last
            ReflectionHelpers.setField(decor.getParent(), "mLastWindowInsets", insets);
        }
        decor.dispatchApplyWindowInsets(insets);
        decor.measure(View.MeasureSpec.makeMeasureSpec(decor.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(decor.getHeight(), View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, decor.getWidth(), decor.getHeight());
        int[] place = new int[2];
        outer.getLocationInWindow(place);
        return decor.getHeight() - (place[1] + outer.getHeight() - outer.getPaddingBottom());
    }

    private static void assertKeyboardCountsOnce(String what, View decor, View outer) {
        String where = what + ", API " + Build.VERSION.SDK_INT;
        int open = roomBelow(decor, outer, true);
        assertTrue(where + ": " + open, open >= KEYBOARD + 8 * 2 && open <= KEYBOARD + 16 * 2);
        assertEquals(where + ", closed", BAR + 16 * 2, roomBelow(decor, outer, false));
    }

    private static final int NO_FLAGS = 0, UNDER_THE_BARS = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;

    /** Without flags Android keeps the window clear itself. With them, as over our pages, it leaves that to us. */
    @Test
    @Config(sdk = {28, 29, 30, 33})
    public void inputWindow_countsTheKeyboardOnce() {
        for (int flags : new int[]{NO_FLAGS, UNDER_THE_BARS}) {
            activity.getWindow().getDecorView().setSystemUiVisibility(flags);
            Dialog dialog = InputWindow.show(activity, "One-time password",
                    Collections.singletonList(new InputWindow.Field("Password", InputType.TYPE_CLASS_TEXT, 9)), "Pair", new InputWindow.Answer() {
                        @Override public CharSequence problem(List<String> values) { return null; }
                        @Override public void done(List<String> values) { }
                    });
            assertKeyboardCountsOnce("Flags " + flags, dialog.getWindow().getDecorView(), outer(dialog));
            dialog.dismiss();
        }
    }

    @Test
    @Config(sdk = {28, 29, 30, 33})
    public void addConsole_countsTheKeyboardOnce() {
        AddComputerManually page = Robolectric.buildActivity(AddComputerManually.class, new android.content.Intent()).setup().get();
        assertKeyboardCountsOnce("Page", page.getWindow().getDecorView(), ((ViewGroup) page.findViewById(android.R.id.content)).getChildAt(0));
    }
}
