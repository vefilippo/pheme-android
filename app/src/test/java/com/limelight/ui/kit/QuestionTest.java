package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.R;
import com.limelight.TestLogSuppressor;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class QuestionTest {
    private ActivityController<Activity> controller;
    private final List<String> events = new ArrayList<>();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(Activity.class);
        controller.get().setTheme(R.style.StreamTheme);
        controller.setup();
    }

    private Dialog show(boolean danger) {
        Dialog dialog = Question.show(controller.get(), "Quit Star Courier?", "Unsaved progress is lost.", "Quit", danger,
                () -> events.add("yes"), () -> events.add("no"));
        ShadowLooper.idleMainLooper();
        return dialog;
    }

    @Test
    public void startsOnNo() {
        for (boolean danger : new boolean[]{false, true}) {
            Dialog dialog = show(danger);
            assertSame(dialog.findViewById(R.id.op_question_no), dialog.getCurrentFocus());
            assertEquals("Quit Star Courier?", ((TextView) dialog.findViewById(R.id.op_question_title)).getText().toString());
            assertEquals("Unsaved progress is lost.", ((TextView) dialog.findViewById(R.id.op_question_message)).getText().toString());
            assertEquals("Quit", ((TextView) dialog.findViewById(R.id.op_question_yes)).getText().toString());
            dialog.dismiss();
        }
    }

    @Test
    public void ok_atOnce_isNo() {
        Dialog dialog = show(true);
        ActionSheetTest.press(dialog, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(dialog.isShowing());
        assertEquals(Collections.singletonList("no"), events);
    }

    @Test
    public void right_thenOk_isYes() {
        Dialog dialog = show(true);
        ActionSheetTest.press(dialog, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertSame(dialog.findViewById(R.id.op_question_yes), dialog.getCurrentFocus());
        ActionSheetTest.press(dialog, KeyEvent.KEYCODE_DPAD_CENTER);
        assertFalse(dialog.isShowing());
        assertEquals(Collections.singletonList("yes"), events);
    }

    @Test
    public void back_isNo_once() {
        Dialog dialog = show(false);
        ActionSheetTest.press(dialog, KeyEvent.KEYCODE_BACK);
        assertFalse(dialog.isShowing());
        dialog.dismiss();
        assertEquals(Collections.singletonList("no"), events);
    }

    @Test
    public void secondAnswer_isIgnored() {
        Dialog dialog = show(false);
        View yes = dialog.findViewById(R.id.op_question_yes), no = dialog.findViewById(R.id.op_question_no);
        yes.performClick();
        no.performClick();
        yes.performClick();
        assertEquals(Collections.singletonList("yes"), events);
    }

    @Test
    public void withoutOnNo_noJustCloses() {
        Dialog dialog = Question.show(controller.get(), "T", "M", "Y", false, () -> events.add("yes"), null);
        ShadowLooper.idleMainLooper();
        ActionSheetTest.press(dialog, KeyEvent.KEYCODE_BACK);
        assertFalse(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void danger_looksDifferent() {
        int danger = ContextCompat.getColor(controller.get(), R.color.op_danger);
        assertEquals(danger, ((TextView) show(true).findViewById(R.id.op_question_yes)).getCurrentTextColor());
        assertNotEquals(danger, ((TextView) show(false).findViewById(R.id.op_question_yes)).getCurrentTextColor());
    }

    @Test
    public void activityDestroyed_closesWithoutAnAnswer() {
        Dialog dialog = show(true);
        controller.pause().stop().destroy();
        assertFalse(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void escape_isNo() {
        Dialog dialog = show(false);
        ActionSheetTest.press(dialog, KeyEvent.KEYCODE_ESCAPE);
        assertFalse(dialog.isShowing());
        assertEquals(Collections.singletonList("no"), events);
    }

    @Test
    public void closedByTheCaller_isNoAnswer() {
        Dialog cancelled = show(false);
        cancelled.cancel();
        assertFalse(cancelled.isShowing());
        Dialog dismissed = show(false);
        dismissed.dismiss();
        assertFalse(dismissed.isShowing());
        ShadowLooper.idleMainLooper();
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void longMessage_scrollsBetweenTitleAndButtons_onTv() {
        checkLongMessage();
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-normal-port-xhdpi")
    public void longMessage_scrollsBetweenTitleAndButtons_onANarrowPhone() {
        checkLongMessage();
    }

    private void checkLongMessage() {
        String message = String.join(" ", Collections.nCopies(800, "words"));
        Dialog dialog = Question.show(controller.get(), "Quit Star Courier?", message, "Quit and start", true, () -> { }, null);
        ShadowLooper.idleMainLooper();
        TextView text = dialog.findViewById(R.id.op_question_message);
        View no = dialog.findViewById(R.id.op_question_no), yes = dialog.findViewById(R.id.op_question_yes);

        assertAllInSight(dialog);
        assertSame(no, dialog.getCurrentFocus());
        assertTrue("starts at the top", isLineInSight(text, 0));

        for (View button : new View[]{no, yes}) {
            button.requestFocus();
            for (int key : new int[]{KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP}) {
                boolean[] seen = new boolean[text.getLineCount()];
                for (int i = 0; i < 60; i++) {
                    for (int line = 0; line < seen.length; line++) seen[line] |= isLineInSight(text, line);
                    ActionSheetTest.press(dialog, key);
                    assertSame(button, dialog.getCurrentFocus());
                    assertAllInSight(dialog);
                }
                for (int line = 0; line < seen.length; line++) assertTrue("line " + line, seen[line]);
                assertTrue(isLineInSight(text, key == KeyEvent.KEYCODE_DPAD_DOWN ? seen.length - 1 : 0));
            }
        }
    }

    private static void assertAllInSight(Dialog dialog) {
        for (int id : new int[]{R.id.op_question_title, R.id.op_question_no, R.id.op_question_yes}) {
            View view = dialog.findViewById(id);
            Rect seen = new Rect();
            assertTrue(view.getGlobalVisibleRect(seen));
            assertEquals(view.getWidth(), seen.width());
            assertEquals(view.getHeight(), seen.height());
            View window = dialog.getWindow().getDecorView();
            assertTrue(new Rect(0, 0, window.getWidth(), window.getHeight()).contains(seen));
        }
    }

    private static boolean isLineInSight(TextView text, int line) {
        Rect seen = new Rect();
        return text.getLocalVisibleRect(seen) && seen.top <= text.getLayout().getLineTop(line)
                && seen.bottom >= text.getLayout().getLineBottom(line);
    }
}
