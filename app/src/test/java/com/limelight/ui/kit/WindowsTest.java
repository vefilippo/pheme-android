package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.utils.Dialog;
import com.limelight.utils.SpinnerDialog;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Messages, progress, input and short messages. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class WindowsTest {
    private static final String LONG_TEXT = String.join(" ", Collections.nCopies(300, "Parole"));

    private ActivityController<Activity> controller;
    private Activity activity;
    private final List<String> events = new ArrayList<>();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        open();
    }

    private void open() {
        controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(R.style.StreamTheme);
        controller.setup();
    }

    private static android.app.Dialog latest() {
        ShadowLooper.idleMainLooper();
        return ShadowDialog.getLatestDialog();
    }

    private android.app.Dialog message() {
        Dialog.displayDialog(activity, "Title", "Text", () -> events.add("closed"));
        return latest();
    }

    // Messages

    @Test
    public void message_startsOnOk_andOkClosesIt() {
        android.app.Dialog window = message();
        assertSame(window.findViewById(R.id.op_message_ok), window.getCurrentFocus());
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(window.isShowing());
        assertEquals(Collections.singletonList("closed"), events);
    }

    @Test
    public void message_backDoesWhatOkDoes_once() {
        for (int key : new int[]{KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE}) {
            events.clear();
            android.app.Dialog window = message();
            ActionSheetTest.press(window, key);
            assertFalse(window.isShowing());
            window.findViewById(R.id.op_message_ok).performClick();
            assertEquals(Collections.singletonList("closed"), events);
        }
    }

    @Test
    public void errorThatEndsTheScreen_doesSoOnBackToo() {
        Dialog.displayDialog(activity, "Error", "Text", true);
        ActionSheetTest.press(latest(), KeyEvent.KEYCODE_BACK);
        assertTrue(activity.isFinishing());
    }

    @Test
    public void help_closesTheMessage_andOpensHelp() {
        android.app.Dialog window = message();
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_LEFT);
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(window.isShowing());
        assertEquals(Collections.singletonList("closed"), events);
        Intent help = Shadows.shadowOf(activity).getNextStartedActivity();
        assertTrue(help.getDataString().contains("Troubleshooting"));
    }

    @Test
    public void closedByItsScreen_isNoAnswer() {
        android.app.Dialog window = message();
        Dialog.closeDialogs(activity);
        assertFalse(window.isShowing());
        window = message();
        controller.pause().stop().destroy();
        assertFalse(window.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void screenOnItsWayOut_opensNothing() {
        activity.finish();
        Dialog.displayDialog(activity, "Error", "Text", true).close();
        SpinnerDialog spinner = SpinnerDialog.displayDialog(activity, "Busy", "Text", false);
        spinner.setMessage("More");
        spinner.dismiss();
        spinner.setMessage("Even more");
        assertNull(latest());
        controller.pause().stop().destroy();
        Dialog.displayDialog(activity, "Error", "Text", true);
        SpinnerDialog.displayDialog(activity, "Busy", "Text", false);
        assertNull(latest());
    }

    @Test
    public void closedBeforeItCouldOpen_staysClosed() throws Exception {
        Thread worker = new Thread(() -> {
            // Both wait for the main thread
            Dialog message = Dialog.displayDialog(activity, "Error", "Text", true);
            activity.runOnUiThread(message::close);
            SpinnerDialog.displayDialog(activity, "Busy", "Text", false).dismiss();
        });
        worker.start();
        worker.join();
        for (android.app.Dialog window : shown()) {
            assertFalse(window.isShowing());
        }
    }

    private static List<android.app.Dialog> shown() {
        ShadowLooper.idleMainLooper();
        return ShadowDialog.getShownDialogs();
    }

    /** A question or a menu must not swallow an error. */
    @Test
    public void error_showsOverAnOpenQuestion() {
        android.app.Dialog question = Question.show(activity, "Quit?", "Text", "Quit", true, () -> events.add("yes"), () -> events.add("no"));
        Dialog.displayDialog(activity, "Error", "Text", true);
        android.app.Dialog error = latest();
        assertTrue(question.isShowing());
        assertTrue(error != question && error.isShowing());
        ActionSheetTest.press(error, KeyEvent.KEYCODE_DPAD_CENTER);
        controller.pause().stop().destroy();
        assertFalse(question.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void pin_isLarge_andSpokenDigitByDigit() {
        Dialog.displayPin(activity, "Enter this PIN", "0427", "Help");
        TextView code = latest().findViewById(R.id.op_message_code);
        assertEquals("0427", code.getText().toString());
        assertEquals("0 4 2 7", code.getContentDescription().toString());
        // At least a tenth of the screen's height
        assertTrue(code.getTextSize() >= activity.getResources().getDisplayMetrics().heightPixels / 10f);
        assertEquals(View.GONE, message().findViewById(R.id.op_message_code).getVisibility());
    }

    // Progress

    @Test
    public void progress_saysWhatItDoes_untilItIsDone() {
        SpinnerDialog spinner = SpinnerDialog.displayDialog(activity, "Busy", "One", false);
        android.app.Dialog window = latest();
        TextView text = window.findViewById(R.id.op_progress_text);
        assertEquals("One", text.getText().toString());
        spinner.setMessage("Two");
        assertEquals("Two", text.getText().toString());
        ActionSheetTest.press(window, KeyEvent.KEYCODE_BACK);
        assertTrue("Back must not hide what goes on", window.isShowing());
        assertFalse(activity.isFinishing());
        spinner.dismiss();
        assertFalse(window.isShowing());
        // Called again and again, it does nothing more
        spinner.dismiss();
        assertFalse(window.isShowing());
    }

    @Test
    public void progress_thatCanBeLeft_endsTheScreenOnBack() {
        SpinnerDialog.displayDialog(activity, "Busy", "One", true);
        ActionSheetTest.press(latest(), KeyEvent.KEYCODE_BACK);
        assertTrue(activity.isFinishing());
    }

    /** The old one stayed open then, and Android complained about a leaked window. */
    @Test
    public void progress_ofAFinishingScreen_canStillBeClosed() {
        SpinnerDialog spinner = SpinnerDialog.displayDialog(activity, "Busy", "One", false);
        android.app.Dialog window = latest();
        activity.finish();
        spinner.dismiss();
        assertFalse(window.isShowing());
    }

    // Input

    private android.app.Dialog input(InputWindow.Field... fields) {
        InputWindow.show(activity, "Title", Arrays.asList(fields), "Go on", new InputWindow.Answer() {
            @Override
            public CharSequence problem(List<String> values) {
                return values.get(0).isEmpty() ? "Type something" : null;
            }

            @Override
            public void done(List<String> values) {
                events.addAll(values);
            }
        });
        return latest();
    }

    private static final InputWindow.Field NUMBER = new InputWindow.Field("Number", InputType.TYPE_CLASS_NUMBER, 4);
    private static final InputWindow.Field TEXT = new InputWindow.Field("Text", InputType.TYPE_CLASS_TEXT, 20);

    static List<EditText> inputs(View view) {
        List<EditText> found = new ArrayList<>();
        if (view instanceof EditText) {
            found.add((EditText) view);
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                found.addAll(inputs(((ViewGroup) view).getChildAt(i)));
            }
        }
        return found;
    }

    @Test
    public void input_withARemote() {
        android.app.Dialog window = input(NUMBER, TEXT);
        List<EditText> inputs = inputs(window.getWindow().getDecorView());
        assertSame(inputs.get(0), window.getCurrentFocus());
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_DOWN);
        assertSame(inputs.get(1), window.getCurrentFocus());
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_DOWN);
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertSame(window.findViewById(R.id.op_input_done), window.getCurrentFocus());

        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_CENTER);
        TextView error = window.findViewById(R.id.op_input_error);
        assertTrue(window.isShowing());
        assertEquals("Type something", error.getText().toString());
        assertEquals(View.VISIBLE, error.getVisibility());

        inputs.get(0).setText("123456");
        inputs.get(1).setText("abc");
        ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(window.isShowing());
        assertEquals(Arrays.asList("1234", "abc"), events);
    }

    @Test
    public void input_theKeyboardsDoneGoesOn_andCancelAndBackDont() {
        android.app.Dialog window = input(TEXT);
        EditText only = inputs(window.getWindow().getDecorView()).get(0);
        only.setText("x");
        only.onEditorAction(EditorInfo.IME_ACTION_DONE);
        assertFalse(window.isShowing());
        assertEquals(Collections.singletonList("x"), events);

        window = input(TEXT);
        window.findViewById(R.id.op_input_cancel).performClick();
        assertFalse(window.isShowing());
        window = input(TEXT);
        ActionSheetTest.press(window, KeyEvent.KEYCODE_BACK);
        assertFalse(window.isShowing());
        assertEquals(Collections.singletonList("x"), events);
    }

    // Short messages

    @Test
    public void shortMessage_hasOurLook() {
        ShortMessage.show(activity, "Done", true);
        assertEquals("Done", ShadowToast.getTextOfLatestToast());
        TextView view = (TextView) ShadowToast.getLatestToast().getView();
        assertNotNull(view);
        assertEquals("Done", view.getText().toString());
        assertEquals(activity.getColor(R.color.op_text), view.getCurrentTextColor());
    }

    // Everything fits

    @Test
    public void everyWindow_fitsEveryScreen() {
        for (String screen : Fit.SCREENS) {
            for (float font : Fit.FONTS) {
                Fit.screen(screen, "it", font);
                open();
                String what = screen + " x" + font;

                Dialog.displayDialog(activity, activity.getString(R.string.conn_error_title), LONG_TEXT, true);
                Fit.check(what, latest());
                Dialog.closeDialogs(activity);

                Dialog.displayDialog(activity, Fit.LONG_NAME, "Breve", true);
                Fit.check(what, latest(), R.id.op_message_title);
                Dialog.closeDialogs(activity);

                Dialog.displayPin(activity, activity.getString(R.string.screens_pin_title), "8888", activity.getString(R.string.screens_pin_help));
                Fit.check(what, latest());
                Dialog.closeDialogs(activity);

                SpinnerDialog.displayDialog(activity, activity.getString(R.string.screens_stream_title),
                        activity.getString(R.string.screens_stage_start, Fit.LONG_NAME), true);
                Fit.check(what, latest());
                SpinnerDialog.closeDialogs(activity);

                android.app.Dialog input = input(new InputWindow.Field(activity.getString(R.string.screens_otp_pin), InputType.TYPE_CLASS_NUMBER, 4),
                        new InputWindow.Field(activity.getString(R.string.screens_otp_passphrase), InputType.TYPE_CLASS_TEXT, 9));
                input.findViewById(R.id.op_input_done).performClick();
                Fit.check(what, input);
                input.dismiss();
            }
        }
    }

    @Test
    public void longMessage_scrollsWithUpAndDown_theFocusStays() {
        Dialog.displayDialog(activity, "Title", LONG_TEXT, true);
        android.app.Dialog window = latest();
        View scroller = window.findViewById(R.id.op_message_scroller);
        for (View button : new View[]{window.findViewById(R.id.op_message_ok), window.findViewById(R.id.op_message_other)}) {
            button.requestFocus();
            for (int i = 0; i < 60; i++) {
                ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_DOWN);
            }
            assertFalse("The end is not in sight", scroller.canScrollVertically(1));
            for (int i = 0; i < 60; i++) {
                ActionSheetTest.press(window, KeyEvent.KEYCODE_DPAD_UP);
            }
            assertEquals(0, scroller.getScrollY());
            assertSame(button, window.getCurrentFocus());
        }
    }

    // Little room

    /** A phone sideways with the largest text and the largest display size, without its status bar. */
    private static final String LOW = "w711dp-h296dp-normal-land-xhdpi-finger";

    private static int dp(int dp) {
        return dp * 2;
    }

    /** How much of a view is in sight. */
    private static int seen(View view) {
        android.graphics.Rect seen = new android.graphics.Rect();
        return view.isShown() && view.getGlobalVisibleRect(seen) ? seen.height() : 0;
    }

    private static void assertWhole(View view) {
        assertTrue(view + " has no size", view.getHeight() > 0);
        assertEquals(view.toString(), view.getHeight(), seen(view));
    }

    /** The text has some room, and all of it can be read. */
    private static void assertReadable(TextView text, android.widget.ScrollView scroller) {
        assertTrue("Room for the text: " + scroller.getHeight(), scroller.getHeight() >= dp(48));
        scroller.scrollTo(0, 0);
        assertFalse(scroller.canScrollVertically(-1));
        scroller.scrollTo(0, 100_000);
        android.graphics.Rect end = new android.graphics.Rect(0, text.getHeight() - 2, text.getWidth(), text.getHeight());
        scroller.offsetDescendantRectToMyCoords(text, end);
        assertTrue("The end is out of reach", end.bottom <= scroller.getScrollY() + scroller.getHeight());
        assertTrue(text.getLayout().getHeight() <= text.getHeight());
        scroller.scrollTo(0, 0);
    }

    @Test
    public void littleHeight_theExplanationCanStillBeRead() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        for (String language : new String[]{"en", "it"}) {
            Fit.screen(LOW, language, 2);
            open();
            Dialog.displayPin(activity, activity.getString(R.string.screens_pin_title), "8888", activity.getString(R.string.screens_pin_help));
            android.app.Dialog pin = latest();
            assertReadable(pin.findViewById(R.id.op_message_text), pin.findViewById(R.id.op_message_scroller));
            assertWhole(pin.findViewById(R.id.op_message_code));
            assertWhole(pin.findViewById(R.id.op_message_ok));
            Dialog.closeDialogs(activity);

            Dialog.displayDialog(activity, Fit.LONG_NAME, LONG_TEXT, true);
            android.app.Dialog message = latest();
            assertReadable(message.findViewById(R.id.op_message_text), message.findViewById(R.id.op_message_scroller));
            assertWhole(message.findViewById(R.id.op_message_ok));
            assertWhole(message.findViewById(R.id.op_message_other));
            Dialog.closeDialogs(activity);

            android.app.Dialog question = Question.show(activity, activity.getString(R.string.home_remove_title, Fit.LONG_NAME),
                    activity.getString(R.string.home_remove_message), activity.getString(R.string.home_remove), true, () -> { }, null);
            ShadowLooper.idleMainLooper();
            assertReadable(question.findViewById(R.id.op_question_message), question.findViewById(R.id.op_question_scroller));
            assertWhole(question.findViewById(R.id.op_question_no));
            assertWhole(question.findViewById(R.id.op_question_yes));
            question.dismiss();
        }
    }

    /** Only where there is too little room does the title scroll away with the text. */
    @Test
    public void normalSizes_theTitleStays() {
        for (String screen : Fit.SCREENS) {
            Fit.screen(screen, "it", 1);
            open();
            Dialog.displayDialog(activity, "Titolo", LONG_TEXT, true);
            android.app.Dialog message = latest();
            android.widget.ScrollView scroller = message.findViewById(R.id.op_message_scroller);
            assertTrue(scroller.canScrollVertically(1));
            scroller.scrollTo(0, 100_000);
            assertWhole(message.findViewById(R.id.op_message_title));
            Dialog.closeDialogs(activity);
        }
    }

    private static void keyboard(android.app.Dialog window, int dp) {
        ((ViewGroup) window.findViewById(android.R.id.content)).getChildAt(0).dispatchApplyWindowInsets(keyboardOf(dp));
        ShadowLooper.idleMainLooper();
    }

    public static android.view.WindowInsets keyboardOf(int dp) {
        return new android.view.WindowInsets.Builder()
                .setInsets(android.view.WindowInsets.Type.statusBars(), android.graphics.Insets.of(0, dp(24), 0, 0))
                .setInsets(android.view.WindowInsets.Type.ime(), android.graphics.Insets.of(0, 0, 0, dp(dp))).build();
    }

    @Test
    public void input_sidewaysWithTheKeyboard_theFieldAndTheErrorCanBeSeen() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        Fit.screen(Fit.SCREENS[2], "it", 1);
        open();
        android.app.Dialog window = input(NUMBER, TEXT);
        View title = window.findViewById(R.id.op_input_title);
        keyboard(window, 200);
        EditText first = inputs(window.getWindow().getDecorView()).get(0);
        assertSame(first, window.getCurrentFocus());
        assertTrue("Of the field: " + seen(first), seen(first) >= dp(40));
        assertWhole(window.findViewById(R.id.op_input_done));

        first.onEditorAction(EditorInfo.IME_ACTION_NEXT);
        window.findViewById(R.id.op_input_done).performClick();
        ShadowLooper.idleMainLooper();
        assertWhole(window.findViewById(R.id.op_input_error));
        assertWhole(window.findViewById(R.id.op_input_done));
        window.getCurrentFocus().requestRectangleOnScreen(new android.graphics.Rect(0, 0, 10, dp(40)));
        assertTrue(seen(window.getCurrentFocus()) >= dp(24));

        keyboard(window, 0);
        assertWhole(title);
        assertWhole(first);
        assertWhole(window.findViewById(R.id.op_input_error));
        window.dismiss();
    }

    /** Sideways the keyboard would cover everything with a typing view of its own. A TV's keyboard may have one. */
    @Test
    public void input_onAPhone_isTypedInOurWindow() {
        int own = EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN;
        Shadows.shadowOf(activity.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true);
        assertEquals(0, inputs(input(TEXT).getWindow().getDecorView()).get(0).getImeOptions() & own);
        Shadows.shadowOf(activity.getPackageManager()).setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, false);
        Fit.screen(Fit.SCREENS[2], "en", 1);
        open();
        for (EditText field : inputs(input(NUMBER, TEXT).getWindow().getDecorView())) {
            assertEquals(own, field.getImeOptions() & own);
        }
    }

    /** With a finger nothing has the focus. The first key gives it to a button, and that has to be OK. */
    @Test
    public void message_openedByTouch_thenAKey_startsOnOk() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        Fit.screen(Fit.SCREENS[1], "en", 1);
        open();
        Dialog.displayDialog(activity, "Title", "Text", true);
        android.app.Dialog window = latest();
        assertNull(window.getCurrentFocus());
        Fit.leaveTouchMode(window.getWindow().getDecorView());
        assertSame(window.findViewById(R.id.op_message_ok), window.getCurrentFocus());
        Dialog.closeDialogs(activity);
    }
}
