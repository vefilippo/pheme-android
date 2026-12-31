package com.limelight.streammenu;

import static com.limelight.streammenu.StreamMenuModel.Id.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.FrameCounter;
import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.streammenu.StreamMenuModel.Id;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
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
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class StreamMenuDialogTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private ActivityController<AppCompatActivity> controller;
    private AppCompatActivity activity;
    private StreamMenuDialog dialog;
    private final List<String> events = new ArrayList<>();
    private StreamMenuState state = StreamMenuModelTest.tvWithHeadset();
    private List<String> keys = Arrays.asList("Esc", "Save", "Save");
    private int level = 6, mouseMode = -1;
    private long time = 10_000;

    private final StreamMenuActions actions = new StreamMenuActions() {
        @Override public StreamMenuState state() { return StreamMenuModelTest.copy(state); }
        @Override public void toggle(Id id) {
            events.add("toggle " + id);
            if (id == SOUND) state.soundOnTv = !state.soundOnTv; else state.statsOn = !state.statsOn;
        }
        @Override public void run(Id id) { events.add("run " + id); }
        @Override public List<String> keyNames() { return keys; }
        @Override public void sendKeys(int position) { events.add("keys " + position); }
        @Override public List<String> mouseModeNames() { return Arrays.asList("Direct", "Trackpad"); }
        @Override public int mouseModePosition() { return mouseMode; }
        @Override public void setMouseMode(int position) { events.add("mouse " + position); }
        @Override public void runCommand(int position) { events.add("command " + position); }
        @Override public void quit() { events.add("quit"); }
        @Override public int maxHeadsetLevel() { return 10; }
        @Override public int headsetLevel() { return level; }
        @Override public void setHeadsetLevel(int l) { level = l; state.headsetPercent = l * 10; }
    };

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(AppCompatActivity.class);
        activity = controller.get();
        activity.setTheme(R.style.StreamTheme);
        controller.setup();
    }

    private void open() {
        dialog = new StreamMenuDialog(activity, actions, () -> events.add("closed"));
        assertTrue(dialog.open());
        ShadowLooper.idleMainLooper();
    }

    private boolean send(int action, int key, int repeat) {
        return dialog.dispatchKeyEvent(new KeyEvent(time, time, action, key, repeat));
    }

    private void press(int key) {
        boolean handled = send(KeyEvent.ACTION_DOWN, key, 0);
        // What the window does with an arrow that no view took
        int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT
                : key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : 0;
        if (!handled && direction != 0) {
            View next = dialog.getCurrentFocus().focusSearch(direction);
            if (next != null) next.requestFocus(direction);
        }
        time += 50;
        send(KeyEvent.ACTION_UP, key, 0);
        time += 1000;
        ShadowLooper.idleMainLooper();
    }

    private Object focused() {
        View focus = dialog.getCurrentFocus();
        return focus == null ? null : focus.getTag();
    }

    private View view(Object tag) {
        return dialog.getWindow().getDecorView().findViewWithTag(tag);
    }

    private void click(Object tag) {
        assertNotNull(tag + " is not there", view(tag));
        view(tag).performClick();
        ShadowLooper.idleMainLooper();
    }

    private String text(int id) {
        return ((TextView) dialog.findViewById(id)).getText().toString();
    }

    private String texts(Object tag) {
        View view = view(tag);
        if (view instanceof TextView) return ((TextView) view).getText().toString();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            all.append(i == 0 ? "" : "|").append(((TextView) ((ViewGroup) view).getChildAt(i)).getText());
        }
        return all.toString();
    }

    @Test
    public void startsOnTheFirstTile() {
        open();
        assertEquals(SOUND, focused());
        assertEquals("Sound|Headset", texts(SOUND));
        assertEquals("Star Courier", text(R.id.op_menu_title));
        assertEquals("Living-room PC", text(R.id.op_menu_pc));
        dialog.dismiss();
        state = StreamMenuModelTest.tv();
        open();
        assertNull(view(SOUND));
        assertEquals(FIX_PICTURE, focused());
    }

    @Test
    public void window_isAtTheBottom_andDoesNotDim() {
        activity.getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        open();
        WindowManager.LayoutParams window = dialog.getWindow().getAttributes();
        assertEquals(0, window.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        assertEquals(WindowManager.LayoutParams.MATCH_PARENT, window.width);
        assertEquals(WindowManager.LayoutParams.WRAP_CONTENT, window.height);
        assertEquals(android.view.Gravity.BOTTOM, window.gravity & android.view.Gravity.VERTICAL_GRAVITY_MASK);
        assertEquals(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION,
                dialog.getWindow().getDecorView().getSystemUiVisibility());
    }

    @Test
    public void sound_staysOpen_andShowsItsNewState() {
        open();
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(dialog.isShowing());
        assertEquals(Collections.singletonList("toggle SOUND"), events);
        assertEquals("Sound|TV", texts(SOUND));
        assertEquals(SOUND, focused());
    }

    @Test
    public void sound_whileExpanded_takesTheVolumeAway_andKeepsTheFocus() {
        open();
        click(MORE);
        assertNotNull(view(HEADSET_VOLUME));
        view(SOUND).requestFocus();
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertNull(view(HEADSET_VOLUME));
        assertEquals(SOUND, focused());
    }

    @Test
    public void stats_staysOpen_andShowsItsNewState() {
        open();
        assertEquals("Stats|Off", texts(STATS));
        view(STATS).requestFocus();
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals("Stats|On", texts(STATS));
        assertEquals(STATS, focused());
        assertTrue(dialog.isShowing());
    }

    @Test
    public void otherTiles_closeAndThenRun() {
        for (Id id : new Id[]{FIX_PICTURE, PHONE, LEAVE}) {
            events.clear();
            open();
            click(id);
            assertFalse(dialog.isShowing());
            assertEquals(Arrays.asList("closed", "run " + id), events);
        }
    }

    @Test
    public void secondClick_isIgnored() {
        open();
        View leave = view(LEAVE), fix = view(FIX_PICTURE);
        leave.performClick();
        fix.performClick();
        assertEquals(Arrays.asList("closed", "run LEAVE"), events);
    }

    @Test
    public void more_keepsTheFocusOnLess_andUpEntersTheActions() {
        open();
        assertEquals("More|Clipboard, keys…", texts(MORE));
        view(MORE).requestFocus();
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(MORE, focused());
        assertEquals("Less|Back to one row", texts(MORE));
        press(KeyEvent.KEYCODE_DPAD_UP);
        assertTrue(String.valueOf(focused()), focused() instanceof Id && focused() != MORE);
        press(KeyEvent.KEYCODE_BACK);
        assertEquals(MORE, focused());
        assertNull(view(ZOOM));
        press(KeyEvent.KEYCODE_BACK);
        assertFalse(dialog.isShowing());
        assertEquals(Collections.singletonList("closed"), events);
    }

    private static final int UP = KeyEvent.KEYCODE_DPAD_UP, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    private static final int LEFT = KeyEvent.KEYCODE_DPAD_LEFT, RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT;

    private void assertPath(Id from, int key, Object... then) {
        view(from).requestFocus();
        for (Object next : then) {
            press(key);
            assertEquals("from " + from, next, focused());
        }
    }

    @Test
    public void more_upAndDownFollowTheColumn() {
        open();
        click(MORE);
        assertPath(PC_COMMANDS, DOWN, QUIT, LEAVE);
        assertPath(LEAVE, UP, QUIT, PC_COMMANDS, PC_COMMANDS);
        assertPath(CLIPBOARD_GET, DOWN, CLIPBOARD_SEND, HEADSET_VOLUME, SOUND);
        assertPath(SOUND, UP, HEADSET_VOLUME, CLIPBOARD_SEND, CLIPBOARD_GET, CLIPBOARD_GET);
        assertPath(ZOOM, DOWN, STATS);
        assertPath(STATS, UP, ZOOM, ZOOM);
        assertPath(SEND_KEYS, DOWN, MOUSE_MODE, SHOW_KEYBOARD, FULL_KEYBOARD, TASK_MANAGER, PHONE);
        assertPath(PHONE, UP, TASK_MANAGER);
        // Below the tiles is nothing
        assertPath(LEAVE, DOWN, LEAVE);
    }

    @Test
    public void more_upAndDownFollowTheColumn_withEntriesMissing() {
        state = StreamMenuModelTest.tv();
        state.connected = state.mouseModeAllowed = false;
        open();
        click(MORE);
        assertPath(CLIPBOARD_GET, DOWN, CLIPBOARD_SEND, STATS);
        assertPath(STATS, UP, CLIPBOARD_SEND);
        assertPath(QUIT, DOWN, LEAVE);
        assertPath(LEAVE, UP, QUIT);
        assertPath(SEND_KEYS, DOWN, SHOW_KEYBOARD);
    }

    /** Columns that don't fit beside each other are below each other, and so can the tiles be. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    public void more_onANarrowScreen_goesThroughTheColumnsBelowEachOther() {
        state = StreamMenuModelTest.phone();
        open();
        click(MORE);
        view(CLIPBOARD_GET).requestFocus();
        int steps = 0;
        while (!StreamMenuModel.tiles(state).contains(focused())) {
            View before = dialog.getCurrentFocus();
            int column = ((View) before.getParent()).getLeft();
            press(DOWN);
            assertTrue("stuck on " + focused(), dialog.getCurrentFocus() != before && ++steps < 30);
            if (focused() instanceof Id && !StreamMenuModel.tiles(state).contains(focused())) {
                assertEquals(column, ((View) dialog.getCurrentFocus().getParent()).getLeft());
            }
        }
        assertEquals(0, dialog.getCurrentFocus().getTop() - ((ViewGroup) dialog.findViewById(R.id.op_menu_tiles)).getChildAt(0).getTop());
    }

    /** Entries scrolled out of sight are behind the tiles, where Android finds them. */
    private void assertTilesKeepTheFocus() {
        state = StreamMenuModelTest.phone();
        open();
        click(MORE);
        assertTrue(dialog.findViewById(R.id.op_menu_scroll).canScrollVertically(1));
        for (Id id : StreamMenuModel.tiles(state)) {
            for (int key : new int[]{DOWN, LEFT, RIGHT}) {
                view(id).requestFocus();
                int row = view(id).getTop();
                press(key);
                assertTrue(id + " " + key + " went to " + focused(), StreamMenuModel.tiles(state).contains(focused()));
                if (key != DOWN) assertEquals(id + " " + key, row, dialog.getCurrentFocus().getTop());
            }
        }
        dialog.dismiss();
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    public void more_sideways_downOnATileStaysOnTheTiles() {
        assertTilesKeepTheFocus();
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void more_sidewaysOnALargerPhone_downOnATileStaysOnTheTiles() {
        assertTilesKeepTheFocus();
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    public void more_upright_downOnATileStaysOnTheTiles() {
        assertTilesKeepTheFocus();
    }

    /** From each entry every other one can be reached, so the focus is never trapped. */
    private void assertArrowsConnectEverything() {
        open();
        click(MORE);
        List<Id> all = new ArrayList<>(StreamMenuModel.tiles(state));
        for (StreamMenuModel.Section section : StreamMenuModel.sections(state)) all.addAll(section.items);
        java.util.Map<Object, java.util.Set<Object>> next = new java.util.HashMap<>();
        for (Id from : all) {
            java.util.Set<Object> there = new java.util.HashSet<>();
            for (int key : new int[]{UP, DOWN, LEFT, RIGHT}) {
                view(from).requestFocus();
                press(key);
                assertNotNull(from + " lost the focus", focused());
                there.add(focused());
            }
            next.put(from, there);
        }
        for (Id from : all) {
            java.util.Set<Object> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<Object> todo = new java.util.ArrayDeque<>();
            todo.add(from);
            while (!todo.isEmpty()) {
                Object at = todo.remove();
                if (seen.add(at)) todo.addAll(next.get(at));
            }
            assertTrue("from " + from + ": " + all + " / " + seen, seen.containsAll(all));
        }
        dialog.dismiss();
    }

    private void assertArrowsConnectEverything_whateverIsThere() {
        for (int bits = 0; bits < 64; bits++) {
            state = (bits & 1) != 0 ? StreamMenuModelTest.tvWithHeadset() : StreamMenuModelTest.tv();
            state.touch = (bits & 2) != 0;
            state.voiceTypingOn = (bits & 4) != 0;
            state.connected = (bits & 8) != 0;
            state.openedByController = (bits & 16) != 0;
            state.tv = state.mouseModeAllowed = (bits & 32) != 0;
            assertArrowsConnectEverything();
        }
    }

    @Test
    public void everyActionCanBeReachedWithArrows() {
        assertArrowsConnectEverything_whateverIsThere();
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    public void everyActionCanBeReachedWithArrows_onANarrowScreen() {
        assertArrowsConnectEverything_whateverIsThere();
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    public void everyActionCanBeReachedWithArrows_whereTheActionsScroll() {
        assertArrowsConnectEverything_whateverIsThere();
    }

    @Test
    public void b_goesBackLikeBack_andEscToo() {
        for (int key : new int[]{KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE}) {
            open();
            click(MORE);
            click(SEND_KEYS);
            assertNotNull(view(0));
            press(key);
            assertEquals(SEND_KEYS, focused());
            press(key);
            assertEquals(MORE, focused());
            press(key);
            assertFalse(dialog.isShowing());
        }
    }

    @Test
    public void back_closesOnlyWhenTheButtonComesUp() {
        for (int key : new int[]{KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE}) {
            open();
            assertTrue(send(KeyEvent.ACTION_DOWN, key, 0));
            assertTrue(dialog.isShowing());
            assertTrue(send(KeyEvent.ACTION_UP, key, 0));
            assertFalse(dialog.isShowing());
        }
    }

    @Test
    public void buttonsHeldFromBefore_doNothing() {
        open();
        for (int key : new int[]{KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_DPAD_RIGHT}) {
            assertTrue(send(KeyEvent.ACTION_DOWN, key, 5));
            assertTrue(send(KeyEvent.ACTION_UP, key, 0));
        }
        ShadowLooper.idleMainLooper();
        assertTrue(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
        assertEquals(SOUND, focused());
    }

    @Test
    public void otherControllerButtons_areEaten_soAndroidDoesNotTurnThemIntoOk() {
        open();
        for (int key : new int[]{KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1}) {
            assertTrue(send(KeyEvent.ACTION_DOWN, key, 0));
            time += 50;
            assertTrue(send(KeyEvent.ACTION_UP, key, 0));
            time += 1000;
        }
        assertTrue(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void startGesture_closes() {
        open();
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 0);
        time += 50;
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 0);
        time += 100;
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 0);
        time += 800;
        assertTrue(dialog.isShowing());
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 0);
        assertFalse(dialog.isShowing());
    }

    @Test
    public void startHeldAlone_doesNotClose() {
        open();
        send(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 0);
        time += 2000;
        send(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 0);
        assertTrue(dialog.isShowing());
    }

    @Test
    public void keysFromTheGamesWindow_onlyGoBack() {
        open();
        click(MORE);
        assertTrue(dialog.keyFromGame(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 0)));
        assertTrue(dialog.keyFromGame(new KeyEvent(time, time, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A, 0)));
        assertTrue(dialog.keyFromGame(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_B, 0)));
        assertTrue(dialog.keyFromGame(new KeyEvent(time, time, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_B, 0)));
        assertEquals("More|Clipboard, keys…", texts(MORE));
        assertEquals(Collections.emptyList(), events);
        assertFalse(dialog.keyFromGame(new KeyEvent(time, time, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP, 0)));
    }

    @Test
    public void sendKeys_byPosition() {
        open();
        click(MORE);
        click(SEND_KEYS);
        assertEquals(0, focused());
        assertEquals("Send keys", text(R.id.op_menu_title));
        click(2);
        assertEquals(Arrays.asList("closed", "keys 2"), events);
    }

    @Test
    public void mouseModes_byPosition() {
        open();
        click(MORE);
        click(MOUSE_MODE);
        click(1);
        assertEquals(Arrays.asList("closed", "mouse 1"), events);
    }

    /** Background and tick, both apart from the focus, and said by a screen reader. */
    @Test
    public void mouseModes_markTheOneInUse_andStartThere() {
        mouseMode = 1;
        open();
        click(MORE);
        click(MOUSE_MODE);
        assertEquals(1, focused());
        assertTrue(view(1).isSelected());
        assertFalse(view(0).isSelected());
        assertNotNull(((TextView) view(1)).getCompoundDrawablesRelative()[2]);
        assertNull(((TextView) view(0)).getCompoundDrawablesRelative()[2]);
        press(LEFT);
        assertEquals(0, focused());
        View marked = view(1), root = dialog.getWindow().getDecorView();
        Bitmap picture = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(picture));
        int[] at = new int[2];
        marked.getLocationInWindow(at);
        assertEquals(ContextCompat.getColor(activity, R.color.op_surface_2), picture.getPixel(at[0] + 6, at[1] + marked.getHeight() / 2));
        assertWholeOutline();
    }

    @Test
    public void mouseModes_unknownOne_marksNone_andOtherListsNeverMark() {
        open();
        click(MORE);
        click(MOUSE_MODE);
        assertEquals(0, focused());
        assertFalse(view(0).isSelected() || view(1).isSelected());
        press(KeyEvent.KEYCODE_BACK);
        mouseMode = 1;
        click(SEND_KEYS);
        assertEquals(0, focused());
        assertFalse(view(1).isSelected());
    }

    @Test
    public void quit_namesTheGame_andStartsOnNo() {
        open();
        click(MORE);
        assertEquals(ContextCompat.getColor(activity, R.color.op_danger), ((TextView) view(QUIT)).getCurrentTextColor());
        click(QUIT);
        assertEquals("Quit Star Courier?", text(R.id.op_question_title));
        assertTrue(text(R.id.op_question_message).contains("unsaved progress is lost"));
        assertSame(dialog.findViewById(R.id.op_question_no), dialog.getCurrentFocus());
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(QUIT, focused());
        assertEquals(Collections.emptyList(), events);
        click(QUIT);
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(Arrays.asList("closed", "quit"), events);
        assertFalse(dialog.isShowing());
    }

    @Test
    public void command_asksFirst_andBackReturnsToItsRow() {
        state.pcCommands = Arrays.asList("Sleep", "Restart");
        open();
        click(MORE);
        click(PC_COMMANDS);
        click(1);
        assertEquals("Run “Restart”?", text(R.id.op_question_title));
        press(KeyEvent.KEYCODE_BACK);
        assertEquals(1, focused());
        click(1);
        dialog.findViewById(R.id.op_question_yes).performClick();
        assertEquals(Arrays.asList("closed", "command 1"), events);
    }

    @Test
    public void noCommands_saysSo_andTheFocusHasAPlace() {
        open();
        click(MORE);
        click(PC_COMMANDS);
        assertTrue(text(R.id.op_menu_empty).startsWith("This PC has no commands"));
        assertSame(dialog.findViewById(R.id.op_menu_back), dialog.getCurrentFocus());
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals(PC_COMMANDS, focused());
    }

    @Test
    public void volume_arrowsChangeIt_backReturns() {
        open();
        click(MORE);
        assertEquals("Headset volume 60%", texts(HEADSET_VOLUME));
        click(HEADSET_VOLUME);
        SeekBar bar = dialog.findViewById(R.id.op_menu_volume);
        assertSame(bar, dialog.getCurrentFocus());
        assertEquals(10, bar.getMax());
        assertEquals(6, bar.getProgress());
        press(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals(7, level);
        assertEquals("70%", text(R.id.op_menu_volume_label));
        press(KeyEvent.KEYCODE_BACK);
        assertEquals(HEADSET_VOLUME, focused());
        assertEquals("Headset volume 70%", texts(HEADSET_VOLUME));
    }

    @Test
    public void headsetUnplugged_whileOpen_movesTheFocusToATileThatIsThere() {
        open();
        state = StreamMenuModelTest.tv();
        ShadowLooper.idleMainLooper(1100, TimeUnit.MILLISECONDS);
        assertNull(view(SOUND));
        assertEquals(FIX_PICTURE, focused());
    }

    @Test
    public void headsetUnplugged_onItsVolume_goesBackToTheActions() {
        open();
        click(MORE);
        click(HEADSET_VOLUME);
        state = StreamMenuModelTest.tv();
        ShadowLooper.idleMainLooper(1100, TimeUnit.MILLISECONDS);
        assertNull(dialog.findViewById(R.id.op_menu_volume));
        assertNotNull(view(ZOOM));
        assertNotNull(dialog.getCurrentFocus());
    }

    @Test
    public void activityDestroyed_closesAtAnyLevel() {
        for (Id id : new Id[]{null, SEND_KEYS, HEADSET_VOLUME, QUIT}) {
            events.clear();
            setUp();
            open();
            if (id != null) {
                click(MORE);
                click(id);
            }
            controller.pause().stop().destroy();
            assertFalse(dialog.isShowing());
            assertEquals(Collections.singletonList("closed"), events);
            ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        }
    }

    @Test
    public void theGameDestroyed_closesTheMenuOnTheOtherScreen() {
        ActivityController<AppCompatActivity> game = Robolectric.buildActivity(AppCompatActivity.class).setup();
        dialog = new StreamMenuDialog(activity, actions, () -> events.add("closed"), game.get());
        dialog.open();
        game.pause().stop().destroy();
        assertFalse(dialog.isShowing());
    }

    @Test
    public void finishingActivity_doesNotOpen() {
        activity.finish();
        dialog = new StreamMenuDialog(activity, actions, () -> events.add("closed"));
        assertFalse(dialog.open());
        assertFalse(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void tapOutsideTheCard_closes() {
        open();
        click(MORE);
        long now = SystemClock.uptimeMillis();
        for (int action : new int[]{MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
            MotionEvent event = MotionEvent.obtain(now, now, action, 5, 5, 0);
            event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            dialog.dispatchTouchEvent(event);
        }
        ShadowLooper.idleMainLooper();
        assertFalse(dialog.isShowing());
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-television-xhdpi")
    public void tv_everythingFitsWithinTheMargins() {
        state.voiceTypingOn = state.openedByController = true;
        open();
        click(MORE);
        View card = dialog.findViewById(R.id.op_menu_card);
        int[] at = new int[2];
        card.getLocationInWindow(at);
        assertEquals(48 * 2, at[0]);
        assertEquals(960 * 2 - 48 * 2, at[0] + card.getWidth());
        assertEquals(27 * 2, dialog.getWindow().getDecorView().getHeight() - at[1] - card.getHeight());
        assertTrue("card is " + card.getHeight(), card.getHeight() <= (540 - 54) * 2);
        assertFalse(dialog.findViewById(R.id.op_menu_scroll).canScrollVertically(1));
        assertEquals(view(SOUND).getTop(), view(LEAVE).getTop());
    }

    /** The pixels just outside the focused view: all accent where the outline's straight parts are. */
    private void assertWholeOutline() {
        View view = dialog.getCurrentFocus(), root = dialog.getWindow().getDecorView();
        Bitmap picture = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(picture));
        int[] at = new int[2];
        view.getLocationInWindow(at);
        int x = at[0] + view.getWidth() / 2, y = at[1] + view.getHeight() / 2, line = 9;
        int accent = ContextCompat.getColor(activity, R.color.op_accent);
        assertEquals("above", accent, picture.getPixel(x, at[1] - line));
        assertEquals("below", accent, picture.getPixel(x, at[1] + view.getHeight() + line - 1));
        assertEquals("before", accent, picture.getPixel(at[0] - line, y));
        assertEquals("after", accent, picture.getPixel(at[0] + view.getWidth() + line - 1, y));
    }

    @Test
    public void outlines_areWhole() {
        open();
        assertWholeOutline();
        click(MORE);
        assertWholeOutline();
        for (Id id : new Id[]{SEND_KEYS, HEADSET_VOLUME, PC_COMMANDS, QUIT}) {
            click(id);
            assertWholeOutline();
            press(KeyEvent.KEYCODE_BACK);
            assertWholeOutline();
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    public void phone_tilesWrap() {
        state = StreamMenuModelTest.phone();
        open();
        assertTrue(view(LEAVE).getTop() > view(FIX_PICTURE).getTop());
        for (Id id : StreamMenuModel.tiles(state)) assertTrue(id.name(), view(id).getHeight() >= 48 * 2);
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    public void phoneSideways_actionsScroll_andTheTilesStayInSight() {
        state = StreamMenuModelTest.phone();
        open();
        click(MORE);
        assertTrue(dialog.findViewById(R.id.op_menu_scroll).canScrollVertically(1));
        View card = dialog.findViewById(R.id.op_menu_card), tiles = dialog.findViewById(R.id.op_menu_tiles);
        assertTrue(tiles.getBottom() <= card.getHeight());
        assertTrue(dialog.findViewById(R.id.op_menu_scroll).getHeight() > 88 * 2);
        for (Id id : StreamMenuModel.tiles(state)) assertTrue(id.name(), view(id).getBottom() <= tiles.getHeight());
    }

    @Test
    @Config(qualifiers = "w640dp-h360dp-land-xhdpi")
    public void touch_listsHaveABackButton() {
        state = StreamMenuModelTest.phone();
        open();
        click(MORE);
        assertEquals(View.GONE, dialog.findViewById(R.id.op_menu_back).getVisibility());
        click(SEND_KEYS);
        dialog.findViewById(R.id.op_menu_back).performClick();
        ShadowLooper.idleMainLooper();
        assertNotNull(view(ZOOM));
    }

    @Test
    @Config(qualifiers = "it-w960dp-h540dp-television-xhdpi")
    public void italian_fitsItsTiles() {
        open();
        for (Id id : StreamMenuModel.tiles(state)) {
            ViewGroup tile = (ViewGroup) view(id);
            for (int i = 0; i < tile.getChildCount(); i++) {
                TextView text = (TextView) tile.getChildAt(i);
                assertEquals(text.getText().toString(), 0, text.getLayout().getEllipsisCount(text.getLineCount() - 1));
            }
        }
        assertEquals("Esci|Il gioco continua", texts(LEAVE));
    }

    /** The video plays behind: the menu must not make the screen work when nothing changed. */
    @Test
    public void refresh_withNothingNew_touchesNoView() {
        open();
        click(MORE);
        click(HEADSET_VOLUME);
        int[] changes = {0};
        FrameCounter counter = new FrameCounter(dialog.getWindow().getDecorView());
        // Scroll bars fade away for a moment after opening
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS);
        watchTexts(dialog.getWindow().getDecorView(), changes);
        counter.reset();
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        assertEquals("on the volume", 0, changes[0]);
        assertEquals("frames on the volume", 0, counter.frames);
        press(KeyEvent.KEYCODE_BACK);
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS);
        watchTexts(dialog.getWindow().getDecorView(), changes);
        changes[0] = 0;
        counter.reset();
        ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS);
        assertEquals("on the actions", 0, changes[0]);
        assertEquals("frames on the actions", 0, counter.frames);
        state.statsOn = true;
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        assertEquals("Stats|On", texts(STATS));
        assertTrue(changes[0] > 0);
    }

    /** Not more than the outline that moves. */
    @Test
    public void arrows_drawOneFrame_andLayNothingOut() {
        open();
        click(MORE);
        ShadowLooper.idleMainLooper(3, TimeUnit.SECONDS);
        FrameCounter counter = new FrameCounter(dialog.getWindow().getDecorView());
        for (int key : new int[]{LEFT, LEFT, UP, UP, RIGHT, RIGHT, DOWN, DOWN, DOWN}) {
            Object before = focused();
            counter.reset();
            press(key);
            assertEquals(before + " to " + focused() + ": layouts", 0, counter.layouts);
            assertEquals(before + " to " + focused() + ": frames", before.equals(focused()) ? 0 : 1, counter.frames);
        }
    }

    @Test
    public void refresh_followsTheHeadsetsOwnWheel() {
        open();
        click(MORE);
        click(HEADSET_VOLUME);
        level = 7;
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS);
        assertEquals(7, ((SeekBar) dialog.findViewById(R.id.op_menu_volume)).getProgress());
    }

    private static void watchTexts(View view, int[] changes) {
        if (view instanceof TextView) {
            ((TextView) view).addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { changes[0]++; }
                @Override public void afterTextChanged(Editable s) {}
            });
        }
        if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) watchTexts(((ViewGroup) view).getChildAt(i), changes);
        }
    }

    @Test
    public void openedByTouch_thenAControllerButton_showsTheFocus() {
        state = StreamMenuModelTest.phone();
        InstrumentationRegistry.getInstrumentation().setInTouchMode(true);
        open();
        assertNull(focused());
        press(KeyEvent.KEYCODE_BUTTON_A);
        assertEquals(FIX_PICTURE, focused());
        assertTrue(dialog.isShowing());
        assertEquals(Collections.emptyList(), events);
    }

    @Test
    public void barsHiddenByTheScreen_stayHidden() {
        Window from = mock(Window.class, RETURNS_DEEP_STUBS), to = mock(Window.class);
        WindowInsetsController controller = mock(WindowInsetsController.class);
        when(to.getInsetsController()).thenReturn(controller);
        when(from.getInsetsController().getSystemBarsBehavior()).thenReturn(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        when(from.getDecorView().getRootWindowInsets()).thenReturn(new WindowInsets.Builder()
                .setVisible(WindowInsets.Type.statusBars(), true).setVisible(WindowInsets.Type.navigationBars(), false).build());
        StreamMenuDialog.copyHiddenBars(from, to);
        verify(controller).setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        verify(controller).hide(WindowInsets.Type.navigationBars());
        verify(controller, never()).hide(WindowInsets.Type.statusBars());
    }
}
