package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Dialog;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Checkable;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The activity has the stream's theme, not ours: the sheet has to bring its own. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class ActionSheetTest {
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
        controller = Robolectric.buildActivity(Activity.class);
        activity = controller.get();
        activity.setTheme(R.style.StreamTheme);
        controller.setup();
    }

    private Dialog show(ActionItem... items) {
        Dialog dialog = ActionSheet.show(activity, "Star Courier", null, Arrays.asList(items),
                id -> events.add("pick " + id), () -> events.add("dismiss"));
        ShadowLooper.idleMainLooper();
        return dialog;
    }

    private static ActionItem item(int id, String label) {
        return new ActionItem(id, label, false, null);
    }

    private static TextView row(Dialog dialog, int position) {
        return (TextView) ((ViewGroup) dialog.findViewById(R.id.op_sheet_items)).getChildAt(position);
    }

    static void press(Dialog dialog, int key) {
        boolean handled = dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
        // What the window does with an arrow that no view took
        int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT
                : key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : 0;
        if (!handled && direction != 0) {
            View next = dialog.getCurrentFocus().focusSearch(direction);
            if (next != null) next.requestFocus(direction);
        }
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void startsOnTheFirstItem() {
        Dialog dialog = show(item(1, "Resume"), item(2, "Details"));
        assertTrue(dialog.isShowing());
        assertNotNull(dialog.getCurrentFocus());
        assertSame(row(dialog, 0), dialog.getCurrentFocus());
    }

    @Test
    public void ok_picksByPosition_evenWithEqualLabels() {
        Dialog dialog = show(item(1, "Copy"), item(2, "Copy"));
        row(dialog, 1).requestFocus();
        press(dialog, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(Arrays.asList("dismiss", "pick 2"), events);
        assertFalse(dialog.isShowing());
    }

    @Test
    public void onlyOneAtATime_andTheFirstStays() {
        Dialog first = show(item(1, "Resume"));
        assertFalse(show(item(2, "Details")).isShowing());
        assertFalse(Question.show(activity, "T", "M", "Y", false, () -> events.add("yes"), null).isShowing());
        assertTrue(first.isShowing());
        assertEquals(Collections.emptyList(), events);

        // Another activity has its own
        ActivityController<Activity> other = Robolectric.buildActivity(Activity.class);
        other.get().setTheme(R.style.StreamTheme);
        other.setup();
        Dialog there = ActionSheet.show(other.get(), "T", null, Collections.singletonList(item(3, "A")), id -> { }, null);
        assertTrue(there.isShowing());
        there.dismiss();

        first.dismiss();
        Dialog question = Question.show(activity, "T", "M", "Y", false, () -> events.add("yes"), null);
        assertTrue(question.isShowing());
        assertFalse(show(item(2, "Details")).isShowing());
        question.cancel();
        assertTrue(show(item(2, "Details")).isShowing());
    }

    @Test
    public void secondPick_isIgnored() {
        Dialog dialog = show(item(1, "Resume"), item(2, "Details"));
        View first = row(dialog, 0), second = row(dialog, 1);
        first.performClick();
        second.performClick();
        assertEquals(Arrays.asList("dismiss", "pick 1"), events);
    }

    @Test
    public void okStillHeldFromOpeningTheSheet_picksNothing() {
        Dialog dialog = show(item(1, "Resume"));
        dialog.dispatchKeyEvent(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 3));
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER));
        ShadowLooper.idleMainLooper();
        assertTrue(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void back_runsOnDismissOnce() {
        Dialog dialog = show(item(1, "Resume"));
        press(dialog, KeyEvent.KEYCODE_BACK);
        assertFalse(dialog.isShowing());
        dialog.dismiss();
        ShadowLooper.idleMainLooper();
        assertEquals(Collections.singletonList("dismiss"), events);
    }

    @Test
    public void touchOutside_closes_andOnTheCardDoesNot() {
        Dialog dialog = show(item(1, "Resume"));
        dialog.findViewById(R.id.op_sheet).performClick();
        assertTrue(dialog.isShowing());
        dialog.findViewById(R.id.op_sheet_outside).performClick();
        assertFalse(dialog.isShowing());
        assertEquals(Collections.singletonList("dismiss"), events);
    }

    @Test
    public void onPick_canOpenAnotherSheet() {
        Dialog[] second = new Dialog[1];
        Dialog first = ActionSheet.show(activity, "One", "More", Collections.singletonList(item(1, "Next")),
                id -> second[0] = show(item(2, "Last")), null);
        ShadowLooper.idleMainLooper();
        row(first, 0).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(first.isShowing());
        assertTrue(second[0].isShowing());
        assertSame(row(second[0], 0), second[0].getCurrentFocus());
    }

    @Test
    public void rows_showDangerAndState() {
        Dialog dialog = show(item(1, "Plain"), new ActionItem(2, "Quit game", true, null),
                new ActionItem(3, "On", false, true), new ActionItem(4, "Off", false, false));
        assertEquals(ContextCompat.getColor(activity, R.color.op_text), row(dialog, 0).getCurrentTextColor());
        assertEquals(ContextCompat.getColor(activity, R.color.op_danger), row(dialog, 1).getCurrentTextColor());
        assertFalse(row(dialog, 0) instanceof Checkable);
        assertTrue(((Checkable) row(dialog, 2)).isChecked());
        assertFalse(((Checkable) row(dialog, 3)).isChecked());
        assertEquals(ResourcesCompat.getFont(activity, R.font.figtree_bold), row(dialog, 0).getTypeface());
        assertNotNull(row(dialog, 0).getForeground());
    }

    @Test
    public void subtitle_hidesWithoutText() {
        assertEquals(View.GONE, show(item(1, "A")).findViewById(R.id.op_sheet_subtitle).getVisibility());
        Dialog with = ActionSheet.show(activity, "T", "On this PC", Collections.singletonList(item(1, "A")), id -> { }, null);
        TextView subtitle = with.findViewById(R.id.op_sheet_subtitle);
        assertEquals(View.VISIBLE, subtitle.getVisibility());
        assertEquals("On this PC", subtitle.getText().toString());
    }

    @Test
    public void longList_scrollsToTheFocus() {
        ActionItem[] items = new ActionItem[40];
        for (int i = 0; i < items.length; i++) items[i] = item(i, "Item " + i);
        Dialog dialog = show(items);
        View sheet = dialog.findViewById(R.id.op_sheet);
        assertTrue(sheet.getHeight() <= dialog.getWindow().getDecorView().getHeight() - 2 * 27 * 2);
        assertEquals(420 * 2, sheet.getWidth());

        for (int i = 1; i < items.length; i++) {
            press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
            assertSame(row(dialog, i), dialog.getCurrentFocus());
            assertWholeWithOutline(row(dialog, i));
        }
        press(dialog, KeyEvent.KEYCODE_DPAD_DOWN);
        assertSame(row(dialog, 39), dialog.getCurrentFocus());
        for (int i = items.length - 2; i >= 0; i--) {
            press(dialog, KeyEvent.KEYCODE_DPAD_UP);
            assertSame(row(dialog, i), dialog.getCurrentFocus());
            assertWholeWithOutline(row(dialog, i));
        }
    }

    private static void assertWholeWithOutline(View row) {
        View list = (View) row.getParent();
        View scroller = (View) list.getParent();
        int room = 6 * 2;
        int top = list.getTop() + row.getTop() - scroller.getScrollY();
        assertTrue(top >= room);
        assertTrue(top + row.getHeight() + room <= scroller.getHeight());
    }

    @Test
    public void activityDestroyed_closesTheSheet() {
        Dialog dialog = show(item(1, "Resume"));
        controller.pause().stop().destroy();
        assertFalse(dialog.isShowing());
        assertEquals(Collections.singletonList("dismiss"), events);
    }

    @Test
    public void finishingActivity_showsNothing() {
        activity.finish();
        assertFalse(show(item(1, "Resume")).isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void barsStayHiddenOverTheStream() {
        int hidden = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        activity.getWindow().getDecorView().setSystemUiVisibility(hidden);
        Dialog dialog = show(item(1, "Resume"));
        assertEquals(hidden, dialog.getWindow().getDecorView().getSystemUiVisibility() & hidden);
    }

    @Test
    public void window_hasNoShadow() {
        Dialog dialog = show(item(1, "Resume"));
        assertEquals(0f, dialog.getWindow().getDecorView().getElevation(), 0f);
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, dialog.getWindow().getAttributes().width);
    }
}
