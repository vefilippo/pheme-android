package com.limelight;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

import androidx.appcompat.app.AppCompatActivity;

import com.limelight.binding.audio.usb.UsbAudioManager;
import com.limelight.binding.audio.usb.UsbHeadsetVolumeKeys;
import com.limelight.binding.input.GameInputDevice;
import com.limelight.binding.input.KeyboardTranslator;
import com.limelight.phonekeyboard.PairPhoneDialog;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.streammenu.SpecialKeys;
import com.limelight.streammenu.StreamMenuActions;
import com.limelight.streammenu.StreamMenuDialog;
import com.limelight.streammenu.StreamMenuModel;
import com.limelight.streammenu.StreamMenuState;
import com.limelight.ui.kit.Device;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.MouseModeOption;
import com.limelight.voicetyping.BadgeCorner;

import java.util.ArrayList;
import java.util.List;

/**
 * Connects the menu shown over a running game with {@link Game}.
 *
 * <p>While it is open, controllers, keys, mouse and touch don't reach the PC. The phone keyboard page (typing, trackpad,
 * combinations) and voice typing still do: they are a separate input, used on purpose.
 */
public class GameMenu implements Game.GameMenuCallbacks, StreamMenuActions {

    public static final long KEY_UP_DELAY = 25;
    private static final long TEST_GAME_FOCUS_DELAY = 10;

    /** Where the settings put the imported keys. */
    public static final String PREF_NAME = "specialPrefs";
    public static final String KEY_NAME = "special_key";

    private final Game game;
    /** Where the menu is shown: the game itself, or the phone's screen while the game is on another display. */
    private final AppCompatActivity host;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private StreamMenuDialog dialog;
    private GameInputDevice opener;
    /** The keys of the list on screen, so that a position means what the user saw. */
    private List<SpecialKeys.Entry> keys = new ArrayList<>();

    public GameMenu(Game game, AppCompatActivity host) {
        this.game = game;
        this.host = host;
    }

    public GameMenu(Game game) {
        this(game, game);
    }

    @Override
    public void showMenu(GameInputDevice device) {
        if (isMenuOpen()) {
            return;
        }
        opener = device;
        dialog = new StreamMenuDialog(host, this, this::onClosed, game);
        if (dialog.open()) {
            game.onMenuOpened();
        } else {
            dialog = null;
        }
    }

    private void onClosed() {
        dialog = null;
        game.onMenuClosed();
    }

    @Override
    public void hideMenu() {
        if (dialog != null) {
            dialog.dismiss();
        }
    }

    @Override
    public boolean isMenuOpen() {
        return dialog != null && dialog.isShowing();
    }

    @Override
    public boolean handleKey(KeyEvent event) {
        return dialog != null && dialog.keyFromGame(event);
    }

    @Override
    public StreamMenuState state() {
        UsbAudioManager usbAudio = UsbAudioManager.getInstance(host);
        StreamMenuState state = new StreamMenuState();
        state.gameName = game.getGameName();
        state.pcName = game.getPcName();
        state.connected = game.connected;
        state.headsetConnected = usbAudio.isHeadsetConnected();
        state.soundOnTv = usbAudio.isSoundOnTv();
        state.drivingHeadset = usbAudio.isDrivingHeadset();
        state.headsetPercent = UsbHeadsetVolumeKeys.percent(usbAudio.getGainLevel());
        state.statsOn = game.isStatsOn();
        state.zoomOn = game.isZoomModeEnabled();
        state.voiceTypingOn = game.isVoiceTypingOn();
        state.voiceCorner = state.voiceTypingOn ? cornerName(game.getVoiceBadgeCorner()) : null;
        state.mouseModeAllowed = game.allowChangeMouseMode;
        state.externalDisplay = host != game || game.isOnExternalDisplay();
        state.tv = Device.isTv(host);
        state.touch = Device.hasTouch(host);
        state.openedByController = opener != null;
        state.controllerMouseOn = opener != null && opener.isMouseOn();
        List<String> commands = game.getServerCmds();
        if (commands != null) {
            state.pcCommands = new ArrayList<>(commands);
        }
        return state;
    }

    private String cornerName(BadgeCorner corner) {
        switch (corner) {
            case BOTTOM_RIGHT: return host.getString(R.string.voice_typing_badge_bottom_right);
            case BOTTOM_LEFT: return host.getString(R.string.voice_typing_badge_bottom_left);
            case TOP_LEFT: return host.getString(R.string.voice_typing_badge_top_left);
            default: return host.getString(R.string.voice_typing_badge_top_right);
        }
    }

    @Override
    public void toggle(StreamMenuModel.Id id) {
        if (id == StreamMenuModel.Id.SOUND) {
            game.toggleSoundOutput();
        } else if (id == StreamMenuModel.Id.STATS) {
            game.toggleHUD();
        }
    }

    @Override
    public void run(StreamMenuModel.Id id) {
        switch (id) {
            case LEAVE: game.disconnect(); break;
            case PHONE: PairPhoneDialog.show(game); break;
            case FIX_PICTURE: withGameFocus(game::refreshVideo); break;
            case CLIPBOARD_GET: withGameFocus(() -> game.getClipboard(0)); break;
            case CLIPBOARD_SEND: withGameFocus(() -> game.sendClipboard(true)); break;
            case VOICE_BADGE: withGameFocus(game::moveVoiceBadgeToNextCorner); break;
            case ZOOM: withGameFocus(game::toggleZoomMode); break;
            case ROTATE: withGameFocus(game::rotateScreen); break;
            case SHOW_KEYBOARD: withGameFocus(game::toggleKeyboard); break;
            case FULL_KEYBOARD: withGameFocus(game::toggleFullKeyboard); break;
            case TASK_MANAGER:
                withGameFocus(() -> game.sendKeys(new short[]{KeyboardTranslator.VK_LCONTROL, KeyboardTranslator.VK_LSHIFT,
                        KeyboardTranslator.VK_ESCAPE}));
                break;
            case CONTROLLER_MOUSE:
                GameInputDevice device = opener;
                if (device != null) {
                    withGameFocus(device::toggleMouse);
                }
                break;
            case GAMEPAD: withGameFocus(game::toggleVirtualController); break;
            case VIRTUAL_KEYS: withGameFocus(game::toggleKeyboardController); break;
            case FLOATING_BUTTON: withGameFocus(game::toggleFloatingButtonVisibility); break;
            case TOUCH_SENSITIVITY: withGameFocus(game::switchTouchSensitivity); break;
            default: throw new IllegalArgumentException(id.name());
        }
    }

    @Override
    public List<String> keyNames() {
        keys = new ArrayList<>();
        if (!PreferenceConfiguration.readPreferences(host).disableDefaultExtraKeys) {
            keys.addAll(SpecialKeys.builtIn());
        }
        SharedPreferences preferences = host.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        SpecialKeys.Custom custom = SpecialKeys.custom(preferences.getString(KEY_NAME, ""));
        keys.addAll(custom.entries);
        if (custom.skipped) {
            ShortMessage.show(host, R.string.stream_menu_some_keys_skipped, true);
        }

        List<String> names = new ArrayList<>();
        for (SpecialKeys.Entry key : keys) {
            names.add(key.name != null ? key.name : host.getString(key.label));
        }
        return names;
    }

    @Override
    public void sendKeys(int position) {
        game.sendKeys(keys.get(position).keys);
    }

    @Override
    public List<String> mouseModeNames() {
        List<String> names = new ArrayList<>();
        for (MouseModeOption mode : game.getMouseModes()) {
            names.add(mode.label);
        }
        return names;
    }

    @Override
    public int mouseModePosition() {
        int inUse = game.getMouseMode();
        List<MouseModeOption> modes = game.getMouseModes();
        for (int i = 0; i < modes.size(); i++) {
            // -1 is the option about the cursor
            if (inUse >= 0 && modes.get(i).index == inUse) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public void setMouseMode(int position) {
        int mode = game.getMouseModes().get(position).index;
        withGameFocus(() -> game.setMouseMode(mode));
    }

    @Override
    public void runCommand(int position) {
        withGameFocus(() -> game.sendExecServerCmd(position));
    }

    @Override
    public void quit() {
        game.quit();
    }

    @Override
    public int maxHeadsetLevel() {
        return UsbAudioManager.maxGainLevel();
    }

    @Override
    public int headsetLevel() {
        return UsbAudioManager.getInstance(host).getGainLevel();
    }

    @Override
    public void setHeadsetLevel(int level) {
        UsbAudioManager.getInstance(host).setGainLevel(level);
    }

    /** Some actions need the game's window to have the focus, which comes back a moment after the menu closed. */
    private void withGameFocus(Runnable action) {
        if (game.isFinishing()) {
            return;
        }
        if (host == game && !game.hasWindowFocus()) {
            handler.postDelayed(() -> withGameFocus(action), TEST_GAME_FOCUS_DELAY);
            return;
        }
        action.run();
    }
}
