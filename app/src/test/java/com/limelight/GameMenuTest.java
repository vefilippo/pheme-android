package com.limelight;

import static com.limelight.streammenu.StreamMenuModel.Id.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Dialog;
import android.content.Context;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.streammenu.StreamMenuModel.Id;
import com.limelight.utils.MouseModeOption;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/** The menu against a stand-in for the stream. It is shown on another activity, as with an external display. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class GameMenuTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private ActivityController<AppCompatActivity> controller;
    private AppCompatActivity host;
    private Game game;
    private GameMenu menu;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        controller = Robolectric.buildActivity(AppCompatActivity.class);
        host = controller.get();
        host.setTheme(R.style.StreamTheme);
        controller.setup();
        game = mock(Game.class);
        game.connected = true;
        game.allowChangeMouseMode = true;
        when(game.getGameName()).thenReturn("Star Courier");
        when(game.getMouseModes()).thenReturn(Arrays.asList(new MouseModeOption(2, "Natural"), new MouseModeOption(-1, "Cursor")));
        menu = new GameMenu(game, host);
    }

    private void open(GameInputDevice device) {
        menu.showMenu(device);
        ShadowLooper.idleMainLooper();
        assertTrue(menu.isMenuOpen());
    }

    private Dialog dialog() {
        return ShadowDialog.getLatestDialog();
    }

    private View view(Object tag) {
        return dialog().getWindow().getDecorView().findViewWithTag(tag);
    }

    private void click(Object... tags) {
        for (Object tag : tags) {
            assertNotNull(tag + " is not there", view(tag));
            view(tag).performClick();
            ShadowLooper.idleMainLooper();
        }
    }

    private void importKeys(String json) {
        host.getSharedPreferences(GameMenu.PREF_NAME, Context.MODE_PRIVATE).edit().putString(GameMenu.KEY_NAME, json).commit();
    }

    private void builtInKeys(boolean on) {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(host).edit()
                .putBoolean("checkbox_enable_clear_default_special_button", !on).commit();
    }

    @Test
    public void opening_releasesWhatIsHeld_andClosingTellsTheGame() {
        open(null);
        verify(game).onMenuOpened();
        verify(game, never()).onMenuClosed();
        menu.showMenu(null);
        verify(game).onMenuOpened();
        menu.hideMenu();
        verify(game).onMenuClosed();
        assertFalse(menu.isMenuOpen());
    }

    @Test
    public void finishingScreen_opensNothing_andHoldsNothing() {
        host.finish();
        menu.showMenu(null);
        assertFalse(menu.isMenuOpen());
        verify(game, never()).onMenuOpened();
    }

    @Test
    public void quit_isTheGamesQuit() {
        open(null);
        click(MORE, QUIT);
        verify(game, never()).quit();
        dialog().findViewById(R.id.op_question_yes).performClick();
        verify(game).quit();
        assertFalse(menu.isMenuOpen());
    }

    @Test
    public void actions_reachTheGame_afterTheMenuClosed() {
        Object[][] table = {{CLIPBOARD_SEND, (Runnable) () -> verify(game).sendClipboard(true)},
                {CLIPBOARD_GET, (Runnable) () -> verify(game).getClipboard(0)},
                {ZOOM, (Runnable) () -> verify(game).toggleZoomMode()},
                {SHOW_KEYBOARD, (Runnable) () -> verify(game).toggleKeyboard()},
                {FULL_KEYBOARD, (Runnable) () -> verify(game).toggleFullKeyboard()},
                {TASK_MANAGER, (Runnable) () -> verify(game).sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT, KeyboardTranslator.VK_ESCAPE})}};
        when(game.getClipboard(0)).thenAnswer(call -> {
            assertFalse("the clipboard is refused while the menu is open", menu.isMenuOpen());
            return true;
        });
        for (Object[] row : table) {
            open(null);
            click(MORE, row[0]);
            assertFalse(menu.isMenuOpen());
            ((Runnable) row[1]).run();
        }
    }

    @Test
    public void tiles_reachTheGame() {
        open(null);
        click(STATS);
        verify(game).toggleHUD();
        assertTrue(menu.isMenuOpen());
        click(FIX_PICTURE);
        verify(game).refreshVideo();
        open(null);
        click(LEAVE);
        verify(game).disconnect();
        verify(game, never()).quit();
    }

    @Test
    public void overTheGameItself_actionsWaitForItsWindow() {
        // The game as its own host: a real activity can't be a mock, so only the wait is checked here
        GameMenu own = new GameMenu(game, game);
        when(game.hasWindowFocus()).thenReturn(false);
        own.run(ZOOM);
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        verify(game, never()).toggleZoomMode();
        when(game.hasWindowFocus()).thenReturn(true);
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        verify(game).toggleZoomMode();

        when(game.hasWindowFocus()).thenReturn(false);
        own.run(ROTATE);
        when(game.isFinishing()).thenReturn(true);
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        when(game.hasWindowFocus()).thenReturn(true);
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        verify(game, never()).rotateScreen();
    }

    @Test
    public void commands_byPosition_andNoneAtAll() {
        when(game.getServerCmds()).thenReturn(null);
        open(null);
        click(MORE, PC_COMMANDS);
        assertNotNull(dialog().findViewById(R.id.op_menu_empty));
        menu.hideMenu();
        when(game.getServerCmds()).thenReturn(new ArrayList<>(Arrays.asList("Sleep", "Sleep")));
        open(null);
        click(MORE, PC_COMMANDS, 1);
        verify(game, never()).sendExecServerCmd(1);
        dialog().findViewById(R.id.op_question_yes).performClick();
        verify(game).sendExecServerCmd(1);
    }

    @Test
    public void mouseModes_useTheGamesList() {
        open(null);
        click(MORE, MOUSE_MODE, 1);
        verify(game).setMouseMode(-1);
    }

    /** On another display some modes are left out, so the position isn't the mode. */
    @Test
    public void mouseModeInUse_isFoundInTheGamesList() {
        when(game.getMouseMode()).thenReturn(2);
        assertEquals(0, menu.mouseModePosition());
        when(game.getMouseMode()).thenReturn(4);
        assertEquals(-1, menu.mouseModePosition());
        // Showing or hiding the cursor is in the list, but is no mode
        when(game.getMouseMode()).thenReturn(-1);
        assertEquals(-1, menu.mouseModePosition());
    }

    @Test
    public void controllerMouse_actsOnTheControllerThatOpened() {
        open(null);
        click(MORE);
        assertNull(view(CONTROLLER_MOUSE));
        menu.hideMenu();
        GameInputDevice pad = mock(GameInputDevice.class);
        when(pad.isMouseOn()).thenReturn(true);
        open(pad);
        click(MORE);
        assertEquals("Mouse with controller On", ((TextView) view(CONTROLLER_MOUSE)).getText().toString());
        click(CONTROLLER_MOUSE);
        verify(pad).toggleMouse();
    }

    @Test
    public void customKeys_followTheBuiltIn_byPosition_andTheBadOneIsMentionedOnce() {
        importKeys("{\"data\":[{\"name\":\"Save\",\"keys\":[\"0x74\"]},{\"name\":\"Bad\",\"keys\":[\"VK_NOPE\"]},{\"name\":\"Save\",\"keys\":[\"0x75\"]}]}");
        open(null);
        click(MORE, SEND_KEYS);
        assertEquals(1, ShadowToast.shownToastCount());
        assertNull(view(16));
        click(15);
        verify(game).sendKeys(new short[]{0x75});
        open(null);
        click(MORE, SEND_KEYS, 0);
        verify(game).sendKeys(new short[]{KeyboardTranslator.VK_ESCAPE});
    }

    @Test
    public void builtInKeys_canBeSwitchedOff() {
        builtInKeys(false);
        importKeys("{\"data\":[{\"name\":\"Save\",\"keys\":[\"0x74\"]}]}");
        open(null);
        click(MORE, SEND_KEYS);
        assertNull(view(1));
        click(0);
        verify(game).sendKeys(new short[]{0x74});
    }

    @Test
    public void screenDestroyed_closes() {
        open(null);
        controller.pause().stop().destroy();
        assertFalse(menu.isMenuOpen());
        verify(game).onMenuClosed();
    }

    /** Home on the phone, while the game goes on on the other display. */
    @Test
    public void screenStopped_closes_andTheGameGetsItsInputBack() {
        open(null);
        click(MORE, QUIT);
        controller.pause();
        assertTrue("still in sight, for example under a permission question", menu.isMenuOpen());
        controller.stop();
        assertFalse(menu.isMenuOpen());
        verify(game).onMenuClosed();
        verify(game, never()).quit();
    }

    @Test
    public void screenNotInSight_opensNothing_andHoldsNothing() {
        controller.pause().stop();
        menu.showMenu(mock(GameInputDevice.class));
        ShadowLooper.idleMainLooper();
        assertFalse(menu.isMenuOpen());
        verify(game, never()).onMenuOpened();
        controller.restart().resume();
        open(null);
        verify(game).onMenuOpened();
    }
}
