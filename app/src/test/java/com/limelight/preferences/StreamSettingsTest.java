package com.limelight.preferences;

import static com.limelight.SettingsBench.choices;
import static com.limelight.SettingsBench.choose;
import static com.limelight.SettingsBench.dialog;
import static com.limelight.SettingsBench.settle;
import static com.limelight.SettingsBench.type;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Vibrator;
import android.text.InputType;
import android.view.Display;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Checkable;
import android.widget.EditText;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.preference.CheckBoxPreference;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.TwoStatePreference;

import com.limelight.DebugInfoActivity;
import com.limelight.AndroidResources;
import com.limelight.R;
import com.limelight.SettingsBench;
import com.limelight.TestLogSuppressor;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.shadows.ShadowDisplay;
import org.robolectric.shadows.ShadowDisplayManager;
import org.robolectric.shadows.ShadowToast;

import java.util.Arrays;
import java.util.List;

/** The settings on a TV of 960 x 540 dp, with a remote. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-land-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class StreamSettingsTest {
    private static final int LEFT = KeyEvent.KEYCODE_DPAD_LEFT, RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT;
    private static final int UP = KeyEvent.KEYCODE_DPAD_UP, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;
    private static final int OK = KeyEvent.KEYCODE_DPAD_CENTER, BACK = KeyEvent.KEYCODE_BACK;

    private SettingsBench settings;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        settings = new SettingsBench(false);
        feature(PackageManager.FEATURE_TOUCHSCREEN, false);
        feature(PackageManager.FEATURE_TELEVISION, true);
    }

    @After
    public void tearDown() {
        settings.close();
    }

    private void feature(String name, boolean present) {
        Shadows.shadowOf(settings.app.getPackageManager()).setSystemFeature(name, present);
    }

    private void phone() {
        feature(PackageManager.FEATURE_TOUCHSCREEN, true);
        feature(PackageManager.FEATURE_TELEVISION, false);
    }

    private List<String> values(String key) {
        return Arrays.asList(Arrays.stream(((ListPreference) settings.preference(key)).getEntryValues())
                .map(CharSequence::toString).toArray(String[]::new));
    }

    // Focus

    @Test
    public void startsOnTheFirstGroup_andShowsTheRowsOfTheOneWithTheFocus() {
        settings.open();
        assertEquals("group Picture", settings.focused());
        assertTrue(settings.focus().isSelected());
        assertEquals("list_resolution", settings.rowKeys().get(0));

        settings.press(DOWN);
        assertEquals("group Sound and microphone", settings.focused());
        assertEquals(SettingsGroups.SOUND.keys, settings.rowKeys());
        settings.press(UP);
        settings.press(UP);
        assertEquals("group Picture", settings.focused());
    }

    @Test
    public void everyGroup_showsItsRowsInOrder() {
        settings.open();
        assertEquals(9, settings.groupNames().size());
        for (SettingsGroups group : SettingsGroups.values()) {
            List<String> present = new java.util.ArrayList<>();
            for (String key : group.keys) {
                if (settings.preference(key) != null) {
                    present.add(key);
                }
            }
            assertEquals(present, settings.rowKeys());
            settings.press(DOWN);
        }
        assertEquals("The last one stays", "group Advanced", settings.focused());
    }

    @Test
    public void rightEntersTheRows_backReturnsToTheGroup_thenLeaves() {
        settings.open();
        settings.press(DOWN);
        settings.press(DOWN);
        settings.press(DOWN);
        settings.press(RIGHT);
        assertEquals("row seekbar_deadzone", settings.focused());
        settings.press(UP);
        assertEquals("row seekbar_deadzone", settings.focused());
        settings.press(DOWN);
        assertEquals("row checkbox_multi_controller", settings.focused());

        settings.press(BACK);
        assertEquals("group Controller", settings.focused());
        assertFalse(settings.activity.isFinishing());
        settings.press(RIGHT);
        assertEquals("Where it was", "row checkbox_multi_controller", settings.focused());
        settings.press(LEFT);
        assertEquals("group Controller", settings.focused());
        settings.press(OK);
        assertEquals("row checkbox_multi_controller", settings.focused());
        settings.press(BACK);
        settings.press(BACK);
        assertTrue(settings.activity.isFinishing());
    }

    @Test
    public void everyPressMovesOneRow_downAndUp_inEveryGroup() {
        settings.open();
        pressThroughEveryGroup();
    }

    @Test
    public void everyPressMovesOneRow_alsoWithTheRowsForATouchscreen() {
        phone();
        settings.open();
        pressThroughEveryGroup();
    }

    /** Counts presses: one per row, and the focused row is whole and out of the edge that a TV may cut off. */
    private void pressThroughEveryGroup() {
        int edge = settings.app.getResources().getDimensionPixelSize(R.dimen.op_margin_vertical);
        for (int group = 0; group < settings.groupNames().size(); group++) {
            List<String> rows = settings.rowKeys();
            settings.press(RIGHT);
            for (int i = 0; i < rows.size(); i++) {
                assertEquals("Down, press " + i, "row " + rows.get(i), settings.focused());
                View row = settings.focus();
                assertTrue(rows.get(i) + " isn't whole", row.getTop() >= 0 && row.getBottom() <= settings.list().getHeight() - edge);
                settings.press(DOWN);
            }
            for (int i = rows.size() - 1; i >= 0; i--) {
                assertEquals("Up, before press " + i, "row " + rows.get(i), settings.focused());
                settings.press(UP);
            }
            settings.press(BACK);
            assertEquals("group " + settings.groupNames().get(group), settings.focused());
            settings.press(DOWN);
        }
    }

    @Test
    public void aRowThatIsOff_canBeRead_butNotChanged() {
        phone();
        settings.global().edit().putBoolean("checkbox_mouse_emulation", false).putBoolean("onscreen_keyboard_autofit", false)
                .putBoolean("checkbox_enable_keyboard", false).commit();
        settings.open();
        // A switch, a slider and a list
        for (String key : new String[]{"analog_scrolling", "seekbar_onscreen_keyboard_height", "keyboard_axi_list"}) {
            assertFalse(key, settings.preference(key).isEnabled());
            View row = settings.row(key);
            assertTrue(key, row.requestFocus());
            settle();
            java.util.Map<String, ?> before = new java.util.HashMap<>(settings.global().getAll());
            for (int press : new int[]{OK, KeyEvent.KEYCODE_ENTER, RIGHT}) {
                settings.press(press);
                assertEquals("row " + key, settings.focused());
            }
            row.performClick();
            tap(row, 0.1f);
            tap(row, 0.9f);
            SeekBar bar = row.findViewById(R.id.op_settings_slider);
            if (bar != null) {
                tap(bar, 0.9f);
                bar.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null);
                settle();
            }
            assertNull(key, dialog());
            assertEquals(key, before, settings.global().getAll());

            assertFalse("A screen reader calls it usable", row.createAccessibilityNodeInfo().isEnabled());
            assertEquals("The outline is dimmed too", 1f, row.getAlpha(), 0);
            assertTrue(((android.view.ViewGroup) row).getChildAt(0).getAlpha() < 1);
        }
        // The same views, back in use
        ((CheckBoxPreference) settings.preference("checkbox_enable_keyboard")).setChecked(true);
        settle();
        View row = settings.row("keyboard_axi_list");
        assertTrue(row.createAccessibilityNodeInfo().isEnabled());
        assertEquals(1f, ((android.view.ViewGroup) row).getChildAt(0).getAlpha(), 0);
        tap(row, 0.5f);
        assertNotNull(dialog());
    }

    @Test
    public void left_onASwitchThatIsOff_goesBackToTheGroup() {
        leftGoesBack("analog_scrolling", "checkbox_mouse_emulation", "group Controller");
    }

    @Test
    public void left_onASliderThatIsOff_goesBackToTheGroup() {
        leftGoesBack("seekbar_onscreen_keyboard_height", "onscreen_keyboard_autofit", "group On-screen controls");
    }

    private void leftGoesBack(String key, String dependsOn, String group) {
        settings.global().edit().putBoolean(dependsOn, false).commit();
        settings.open();
        assertFalse(settings.preference(key).isEnabled());
        settings.row(key).requestFocus();
        settle();
        java.util.Map<String, ?> before = new java.util.HashMap<>(settings.global().getAll());
        settings.press(RIGHT);
        settings.press(OK);
        assertEquals("row " + key, settings.focused());
        settings.press(LEFT);
        assertEquals(group, settings.focused());
        assertEquals(before, settings.global().getAll());
        settings.press(RIGHT);
        assertEquals("row " + key, settings.focused());
    }

    /** A finger or a mouse, at this part of the width. */
    private static void tap(View view, float where) {
        long now = android.os.SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            view.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, action, view.getWidth() * where, view.getHeight() / 2f, 0));
        }
        settle();
    }

    @Test
    public void slider_withoutATouchscreen_changesWithAMouse() {
        settings.global().edit().putInt("seekbar_bitrate_kbps", 20000).commit();
        settings.open();
        View row = settings.row("seekbar_bitrate_kbps");
        tap(row, 0.8f);
        assertEquals(21000, settings.global().getInt("seekbar_bitrate_kbps", 0));
        tap(row, 0.2f);
        tap(row, 0.2f);
        assertEquals(19000, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertEquals("19 Mbps", settings.value("seekbar_bitrate_kbps"));

        // The arrows beside the value do what they show
        View value = row.findViewById(R.id.op_settings_value);
        android.graphics.Rect bounds = new android.graphics.Rect(0, 0, value.getWidth(), value.getHeight());
        ((android.view.ViewGroup) row).offsetDescendantRectToMyCoords(value, bounds);
        tap(row, (bounds.left + 1f) / row.getWidth());
        assertEquals(18000, settings.global().getInt("seekbar_bitrate_kbps", 0));
        tap(row, (bounds.right - 1f) / row.getWidth());
        assertEquals(19000, settings.global().getInt("seekbar_bitrate_kbps", 0));

        // OK has no side
        settings.row("seekbar_bitrate_kbps").requestFocus();
        settings.press(OK);
        assertEquals(19000, settings.global().getInt("seekbar_bitrate_kbps", 0));
    }

    @Test
    public void slider_withATouchscreen_ignoresATapBesideItsBar() {
        phone();
        settings.global().edit().putInt("seekbar_bitrate_kbps", 20000).commit();
        settings.open();
        View row = settings.row("seekbar_bitrate_kbps");
        long now = android.os.SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            row.dispatchTouchEvent(android.view.MotionEvent.obtain(now, now, action, row.getWidth() * 0.8f, 20, 0));
        }
        settle();
        assertEquals(20000, settings.global().getInt("seekbar_bitrate_kbps", 0));
    }

    @Test
    public void openingTheSettings_changesNoGlobalValue_becauseOfTheActiveProfile() {
        for (boolean profileUnlocks : new boolean[]{true, false}) {
            settings.global().edit().putString("list_fps", "120").putInt("seekbar_bitrate_kbps", 12345)
                    .putBoolean("checkbox_unlock_fps", !profileUnlocks).commit();
            java.util.Map<String, Object> options = new java.util.HashMap<>(settings.global().getAll());
            options.put("checkbox_unlock_fps", profileUnlocks);
            com.limelight.profiles.SettingsProfile profile = new com.limelight.profiles.SettingsProfile(
                    java.util.UUID.randomUUID(), "Sofa", 1, 1, options);
            com.limelight.profiles.ProfilesManager profiles = com.limelight.profiles.ProfilesManager.getInstance();
            profiles.add(profile);
            profiles.setActive(profile.getUuid());
            try {
                settings.open();
                assertEquals("Profile unlocks: " + profileUnlocks, "120", settings.global().getString("list_fps", null));
                assertEquals(12345, settings.global().getInt("seekbar_bitrate_kbps", 0));
                assertTrue(values("list_fps").contains("120"));
            } finally {
                settings.close();
                profiles.delete(profile.getUuid());
            }
        }
    }

    @Test
    public void bothImports_storeTheFile_alsoWhenAndroidClosedTheAppMeanwhile() {
        phone();
        settings.global().edit().putString("keyboard_axi_list", "OSC_Keyboard_1").commit();
        for (boolean closed : new boolean[]{false, true}) {
            settings.app.getSharedPreferences("OSC_Keyboard_1", 0).edit().clear().putString("old", "x").commit();
            settings.app.getSharedPreferences(com.limelight.GameMenu.PREF_NAME, 0).edit().clear().commit();
            settings.open();
            pickFile("import_keyboard_file", "{\"key\":\"value\"}", closed);
            assertEquals(java.util.Collections.singletonMap("key", "value"),
                    settings.app.getSharedPreferences("OSC_Keyboard_1", 0).getAll());
            pickFile("import_special_button_file", "{\"data\":[]}", closed);
            assertEquals("{\"data\":[]}", settings.app.getSharedPreferences(com.limelight.GameMenu.PREF_NAME, 0)
                    .getString(com.limelight.GameMenu.KEY_NAME, null));
            settings.close();
        }
    }

    private void pickFile(String key, String text, boolean closed) {
        settings.click(key);
        int request = Shadows.shadowOf(settings.activity).getNextStartedActivityForResult().requestCode;
        if (closed) {
            settings.closeAndReopen();
        }
        android.net.Uri uri = android.net.Uri.parse("content://files/" + key);
        Shadows.shadowOf(settings.app.getContentResolver()).registerInputStream(uri,
                new java.io.ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        org.robolectric.util.ReflectionHelpers.callInstanceMethod(Activity.class, settings.activity, "onActivityResult",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, request),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(int.class, Activity.RESULT_OK),
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Intent.class, new Intent().setData(uri)));
        settle();
    }

    @Test
    public void aChangedSetting_neverMovesTheFocus() {
        settings.open();
        settings.row("checkbox_mouse_emulation").requestFocus();
        settings.press(OK);
        assertEquals("row checkbox_mouse_emulation", settings.focused());
        assertFalse(settings.global().getBoolean("checkbox_mouse_emulation", true));
        assertFalse(settings.preference("analog_scrolling").isEnabled());

        // These fill the lists of the picture again
        settings.row("checkbox_unlock_fps").requestFocus();
        settings.press(OK);
        settle();
        assertEquals("row checkbox_unlock_fps", settings.focused());
        settings.row("edit_diy_w_h").requestFocus();
        settings.press(OK);
        type("1600x900");
        assertEquals("row edit_diy_w_h", settings.focused());
        assertTrue(values("list_resolution").contains("1600x900"));
        settings.row("list_fps").requestFocus();
        settings.press(OK);
        choose(0);
        assertEquals("row list_fps", settings.focused());
    }

    @Test
    public void aWheelThatMovesTheFocusedRowAway_doesNotShowAnotherGroup() {
        settings.open();
        while (!settings.focused().equals("group Advanced")) {
            settings.press(DOWN);
        }
        settings.press(RIGHT);
        java.util.List<String> rows = settings.rowKeys();
        settings.list().scrollBy(0, 100000);
        settle();
        assertEquals(rows, settings.rowKeys());
        assertEquals("group Advanced", settings.focused());
    }

    @Test
    public void aMouseClickOnAGroup_showsIt_whileTheFocusIsInAnother() {
        settings.open();
        settings.press(DOWN);
        settings.press(RIGHT);
        settings.groups().getChildAt(3).performClick();
        settle();
        assertEquals("seekbar_deadzone", settings.rowKeys().get(0));
        assertTrue(settings.groups().getChildAt(3).isSelected());
        assertTrue(settings.focused(), settings.focused().equals("group Controller") || settings.focused().equals("row seekbar_deadzone"));
    }

    // Rows

    @Test
    public void slider_changesWithLeftAndRight_andUpAndDownLeaveIt() {
        settings.global().edit().putInt("seekbar_bitrate_kbps", 20000).commit();
        settings.open();
        assertEquals("20 Mbps", settings.value("seekbar_bitrate_kbps"));
        settings.row("seekbar_bitrate_kbps").requestFocus();
        settings.press(RIGHT);
        assertEquals(21000, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertEquals("21 Mbps", settings.value("seekbar_bitrate_kbps"));
        settings.press(LEFT);
        settings.press(LEFT);
        assertEquals(19000, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertEquals("row seekbar_bitrate_kbps", settings.focused());
        settings.press(UP);
        assertEquals("row list_fps", settings.focused());
        assertEquals(View.GONE, settings.row("seekbar_bitrate_kbps").findViewById(R.id.op_settings_slider).getVisibility());
    }

    @Test
    public void slider_keepsAStoredValueOutsideItsRangeOrSteps_untilItIsChanged() {
        settings.global().edit().putInt("seekbar_bitrate_kbps", 450300).putInt("seekbar_trackpad_sensitivity_x", 37).commit();
        settings.open();
        assertEquals("450.3 Mbps", settings.value("seekbar_bitrate_kbps"));
        assertEquals("37%", settings.value("seekbar_trackpad_sensitivity_x"));
        settings.row("seekbar_bitrate_kbps").requestFocus();
        settings.press(RIGHT);
        assertEquals(450300, settings.global().getInt("seekbar_bitrate_kbps", 0));
        settings.press(LEFT);
        assertEquals(300000, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertEquals(37, settings.global().getInt("seekbar_trackpad_sensitivity_x", 0));
    }

    @Test
    public void slider_canBeDragged_withATouchscreen() {
        phone();
        settings.global().edit().putInt("seekbar_bitrate_kbps", 450300).commit();
        settings.open();
        SeekBar bar = settings.row("seekbar_bitrate_kbps").findViewById(R.id.op_settings_slider);
        assertEquals(View.VISIBLE, bar.getVisibility());
        assertFalse(bar.isFocusable());
        SeekBar.OnSeekBarChangeListener finger = Shadows.shadowOf(bar).getOnSeekBarChangeListener();
        finger.onStartTrackingTouch(bar);
        finger.onStopTrackingTouch(bar);
        assertEquals("Only touched", 450300, settings.global().getInt("seekbar_bitrate_kbps", 0));

        finger.onStartTrackingTouch(bar);
        bar.setProgress(9700);
        finger.onProgressChanged(bar, 9700, true);
        assertEquals(450300, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertTrue(((TextView) settings.row("seekbar_bitrate_kbps").findViewById(R.id.op_settings_value)).getText().toString().contains("10 Mbps"));
        finger.onStopTrackingTouch(bar);
        settle();
        assertEquals(10000, settings.global().getInt("seekbar_bitrate_kbps", 0));
    }

    @Test
    public void choice_opensOnTheCurrentValue_andMarksOnlyThat() {
        settings.global().edit().putString("frame_pacing", "balanced").commit();
        settings.open();
        assertEquals(((ListPreference) settings.preference("frame_pacing")).getEntry().toString(), settings.value("frame_pacing"));
        settings.click("frame_pacing");
        assertSame(choices().getChildAt(3), dialog().getCurrentFocus() != null ? dialog().getCurrentFocus() : choices().findFocus());
        assertTrue(((Checkable) choices().getChildAt(3)).isChecked());
        assertFalse(choices().getChildAt(0) instanceof Checkable);
        choose(5);
        assertNull(dialog());
        assertEquals("smoothness", settings.global().getString("frame_pacing", null));
        assertEquals(((ListPreference) settings.preference("frame_pacing")).getEntry().toString(), settings.value("frame_pacing"));
    }

    @Test
    public void choice_showsAStoredValueThatIsNotOnOffer() {
        settings.global().edit().putString("list_video_scale_mode", "zoomed").commit();
        settings.open();
        assertEquals("zoomed", settings.value("list_video_scale_mode"));
        settings.click("list_video_scale_mode");
        dialog().cancel();
        assertEquals("zoomed", settings.global().getString("list_video_scale_mode", null));
    }

    @Test
    public void text_isStoredWithOk_andNotWithCancel() {
        settings.open();
        settings.click("voice_typing_server_url");
        EditText input = dialog().findViewById(R.id.op_input_text);
        assertTrue(input.isFocused());
        assertEquals(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI, input.getInputType());
        input.setText("http://10.0.0.2:9000");
        dialog().findViewById(R.id.op_input_cancel).performClick();
        settle();
        assertNull(dialog());
        assertEquals("", settings.global().getString("voice_typing_server_url", ""));

        settings.click("voice_typing_server_url");
        type("http://10.0.0.2:9000");
        assertNull(dialog());
        assertEquals("http://10.0.0.2:9000", settings.global().getString("voice_typing_server_url", ""));
        assertEquals("http://10.0.0.2:9000", settings.value("voice_typing_server_url"));
    }

    @Test
    public void token_isNeverShown() {
        settings.global().edit().putString("voice_typing_server_token", "secret").commit();
        settings.open();
        assertEquals("••••••", settings.value("voice_typing_server_token"));
        settings.click("voice_typing_server_token");
        assertEquals(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                ((EditText) dialog().findViewById(R.id.op_input_text)).getInputType());
    }

    @Test
    public void typedText_survivesThatAndroidClosesTheApp() {
        settings.open();
        settings.click("voice_typing_server_url");
        ((EditText) dialog().findViewById(R.id.op_input_text)).setText("http://half");
        settings.closeAndReopen();
        assertNotNull(dialog());
        assertEquals("http://half", ((EditText) dialog().findViewById(R.id.op_input_text)).getText().toString());
        dialog().findViewById(R.id.op_input_ok).performClick();
        settle();
        assertEquals("http://half", settings.global().getString("voice_typing_server_url", ""));
    }

    @Test
    public void reset_asksFirst_andStartsOnNo() {
        phone();
        settings.global().edit().putBoolean("checkbox_enable_keyboard", true).putString("keyboard_axi_list", "OSC_Keyboard_1").commit();
        settings.app.getSharedPreferences("OSC", 0).edit().putString("a", "b").commit();
        settings.app.getSharedPreferences("OSC_Keyboard_1", 0).edit().putString("a", "b").commit();
        settings.app.getSharedPreferences("OSC_Keyboard", 0).edit().putString("a", "b").commit();
        settings.open();
        for (String key : new String[]{"option_reset_osc_preference", "option_reset_osc"}) {
            String file = key.equals("option_reset_osc") ? "OSC_Keyboard_1" : "OSC";
            settings.click(key);
            assertTrue(dialog().findViewById(R.id.op_question_no).isFocused());
            dialog().findViewById(R.id.op_question_no).performClick();
            settle();
            assertEquals(1, settings.app.getSharedPreferences(file, 0).getAll().size());
            settings.click(key);
            dialog().findViewById(R.id.op_question_yes).performClick();
            settle();
            assertEquals(0, settings.app.getSharedPreferences(file, 0).getAll().size());
        }
        assertEquals(1, settings.app.getSharedPreferences("OSC_Keyboard", 0).getAll().size());
    }

    @Test
    public void everyRow_opensOrChangesSomething_withoutACrash() {
        phone();
        settings.open();
        for (SettingsGroups group : SettingsGroups.values()) {
            for (String key : group.keys) {
                Preference row = settings.preference(key);
                // These have tests of their own. FileProvider, which the export needs, can't read the paths of a PC with Windows.
                if (row == null || !row.isEnabled() || key.equals("list_languages") || key.equals("checkbox_enable_microphone")
                        || key.equals("export_keyboard_file")) {
                    continue;
                }
                settings.click(key);
                if (row instanceof ListPreference || row instanceof EditTextPreference || row instanceof ResetPreference) {
                    assertNotNull(key, dialog());
                }
                if (row instanceof TwoStatePreference) {
                    assertEquals(key, ((TwoStatePreference) row).isChecked(), settings.global().getBoolean(key, false));
                    assertEquals(key, ((TwoStatePreference) row).isChecked(),
                            ((Checkable) settings.row(key).findViewById(android.R.id.checkbox)).isChecked());
                }
                if (dialog() != null) {
                    dialog().cancel();
                    settle();
                }
            }
        }
    }

    @Test
    public void debugInfo_opens() {
        settings.open();
        settings.click("pref_debug_info");
        assertEquals(DebugInfoActivity.class.getName(),
                Shadows.shadowOf(settings.activity).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void files_arePickedWithAndroidsPicker_orItSaysThereIsNone() {
        phone();
        settings.open();
        settings.click("import_keyboard_file");
        Intent picker = Shadows.shadowOf(settings.activity).getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());
        assertEquals("application/json", picker.getType());

        Shadows.shadowOf(settings.app).checkActivities(true);
        settings.click("import_special_button_file");
        assertEquals("This device has no app to choose a file with.", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void release_saysTheVersion() {
        settings.open();
        assertTrue(settings.preference("option_software_release").getSummary().toString().contains(com.limelight.BuildConfig.VERSION_NAME));
    }

    // Conditions

    @Test
    public void rowsHiddenOnThisDevice_areInNoGroup() {
        feature("com.nvidia.feature.shield", true);
        Shadows.shadowOf((Vibrator) settings.app.getSystemService(Context.VIBRATOR_SERVICE)).setHasVibrator(false);
        settings.open();
        for (String key : new String[]{"checkbox_absolute_mouse_mode", "checkbox_vibrate_fallback", "checkbox_show_onscreen_controls",
                "checkbox_enable_keyboard", "checkbox_enable_hdr", "checkbox_usb_driver"}) {
            assertNull(key, settings.preference(key));
        }
        assertNotNull(settings.preference("seekbar_keyboard_axi_opacity"));
        assertTrue(settings.groupNames().contains("On-screen controls"));
    }

    @Test
    public void dependencies_workBetweenGroupsToo() {
        phone();
        feature(PackageManager.FEATURE_USB_HOST, true);
        feature(PackageManager.FEATURE_SENSOR_ACCELEROMETER, true);
        settings.open();
        // Row, and what it depends on
        String[][] pairs = {{"checkbox_auto_invert_video_resolution", "checkbox_auto_orientation"},
                {"list_microphone_device", "checkbox_enable_microphone"}, {"checkbox_usb_bind_all", "checkbox_usb_driver"},
                {"analog_scrolling", "checkbox_mouse_emulation"},
                {"checkbox_force_device_motion", "checkbox_gamepad_motion_fallback"},
                {"checkbox_enable_floating_button", "checkbox_enable_quit_dialog"},
                {"seekbar_onscreen_keyboard_height", "onscreen_keyboard_autofit"},
                {"checkbox_only_show_L3R3", "checkbox_show_onscreen_controls"}, {"keyboard_axi_list", "checkbox_enable_keyboard"},
                {"seekbar_touch_sensitivity_opacity_x", "checkbox_enable_touch_sensitivity"},
                {"checkbox_enable_perf_logging", "checkbox_enable_perf_overlay"}, {"share_performance_logs", "checkbox_enable_perf_logging"}};
        for (String[] pair : pairs) {
            CheckBoxPreference on = (CheckBoxPreference) settings.preference(pair[1]);
            Preference row = settings.preference(pair[0]);
            on.setChecked(true);
            boolean chained = on.isEnabled();
            assertEquals(pair[0], chained, row.isEnabled());
            on.setChecked(false);
            settle();
            assertFalse(pair[0], row.isEnabled());
            assertFalse(pair[0], settings.row(pair[0]).createAccessibilityNodeInfo().isEnabled());
            on.setChecked(true);
        }
    }

    /** It is about every mouse mode, not only the mouse with a controller. */
    @Test
    public void rememberingTheMouseMode_needsNoOtherSetting() {
        settings.global().edit().putBoolean("checkbox_mouse_emulation", false).commit();
        settings.open();
        CheckBoxPreference remember = (CheckBoxPreference) settings.preference("checkbox_remember_mouse_mode");
        assertTrue(remember.isEnabled());
        settings.row("checkbox_remember_mouse_mode").requestFocus();
        settings.press(OK);
        assertTrue(settings.global().getBoolean("checkbox_remember_mouse_mode", false));
    }

    @Test
    public void tv_offersNoNativeResolution_andNothingLargerThanItsScreen() {
        settings.open();
        assertEquals(Arrays.asList("640x360", "854x480", "1280x720", "1920x1080"), values("list_resolution"));
        assertEquals(Arrays.asList("30", "60", "59.94"), values("list_fps"));
    }

    @Test
    public void aValueLargerThanTheScreen_becomesTheLargestThatFits_withItsBitrate() {
        settings.global().edit().putString("list_resolution", "3840x2160").putString("list_fps", "120")
                .putInt("seekbar_bitrate_kbps", 1).commit();
        settings.open();
        assertEquals("1920x1080", settings.global().getString("list_resolution", null));
        assertEquals("60", settings.global().getString("list_fps", null));
        assertEquals(PreferenceConfiguration.getDefaultBitrate("1920x1080", "60"), settings.global().getInt("seekbar_bitrate_kbps", 0));
    }

    @Test
    @Config(qualifiers = "w1920dp-h1080dp-land-television-xhdpi")
    public void a4kTv_offers4k() {
        settings.open();
        assertTrue(values("list_resolution").contains("3840x2160"));
        assertEquals(6, values("list_resolution").size());
    }

    @Test
    public void aFastScreen_offersItsFrameRates() {
        screen(1920, 1080, 120);
        settings.open();
        assertTrue(values("list_fps").containsAll(Arrays.asList("30", "60", "90", "120")));
    }

    @Test
    public void unlock_offersEveryFrameRate_andLockingTakesThemAway() {
        settings.open();
        settings.click("checkbox_unlock_fps");
        assertTrue(values("list_fps").containsAll(Arrays.asList("90", "120")));
        settings.click("list_fps");
        choose(values("list_fps").indexOf("120"));
        assertEquals("120", settings.global().getString("list_fps", null));
        settings.click("checkbox_unlock_fps");
        assertFalse(values("list_fps").contains("90"));
        assertEquals("60", settings.global().getString("list_fps", null));
        assertEquals(((ListPreference) settings.preference("list_fps")).getEntry().toString(), settings.value("list_fps"));
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-port-420dpi")
    public void phone_offersItsOwnResolution_andWarnsAboutIt() {
        phone();
        screen(1644, 3840, 60);
        settings.open();
        List<String> values = values("list_resolution");
        String own = values.get(values.size() - 1);
        assertEquals("3840x1644", own);
        assertTrue(((ListPreference) settings.preference("list_resolution")).getEntries()[values.size() - 1].toString().startsWith("Native"));

        settings.click("list_resolution");
        choose(values.size() - 1);
        assertEquals(own, settings.global().getString("list_resolution", null));
        assertNotNull("No warning", dialog());
        dialog().dismiss();
        settings.click("list_resolution");
        choose(0);
        assertNull("A warning for 360p", dialog());
    }

    @Test
    public void aNativeFrameRate_warns() {
        screen(1920, 1080, 75);
        settings.open();
        List<String> values = values("list_fps");
        assertEquals("75", values.get(values.size() - 1));
        settings.click("list_fps");
        choose(values.size() - 1);
        assertNotNull(dialog());
        assertEquals("75", settings.global().getString("list_fps", null));
    }

    @Test
    public void resolutionAndFrameRate_setTheBitrate_andItsRowShowsIt() {
        settings.open();
        settings.click("list_resolution");
        choose(3);
        settings.click("list_fps");
        choose(0);
        int bitrate = PreferenceConfiguration.getDefaultBitrate("1920x1080", "30");
        assertEquals(bitrate, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertEquals(((SeekBarPreference) settings.preference("seekbar_bitrate_kbps")).describe(bitrate), settings.value("seekbar_bitrate_kbps"));
    }

    @Test
    public void customBitrate_canGoPastTheSlider() {
        settings.open();
        settings.click("edit_diy_bitrate");
        type("450,5");
        assertEquals(450500, settings.global().getInt("seekbar_bitrate_kbps", 0));
        assertEquals("450.5", settings.global().getString("edit_diy_bitrate", null));
        assertEquals("450.5 Mbps", settings.value("seekbar_bitrate_kbps"));
        settings.click("edit_diy_bitrate");
        type("");
        assertEquals("450.5", settings.global().getString("edit_diy_bitrate", null));
        settings.click("edit_diy_bitrate");
        type(".");
        assertEquals(450500, settings.global().getInt("seekbar_bitrate_kbps", 0));
    }

    /** Typed key by key: the field itself must let the comma in, or 0,5 becomes 05. */
    @Test
    public void decimals_canBeTypedWithACommaOrAPoint() {
        settings.open();
        for (String key : new String[]{"edit_diy_bitrate", "custom_refresh_rate"}) {
            for (String mark : new String[]{",", "."}) {
                settings.click(key);
                android.widget.EditText input = dialog().findViewById(R.id.op_input_text);
                assertEquals("The keyboard of numbers", android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL, input.getInputType());
                input.getText().clear();
                for (String character : new String[]{"4", "8", mark, "5", "x"}) {
                    input.getText().append(character);
                }
                dialog().findViewById(R.id.op_input_ok).performClick();
                settle();
                assertEquals(key + mark, "48.5", settings.global().getString(key, null));
            }
        }
        assertEquals(48500, settings.global().getInt("seekbar_bitrate_kbps", 0));
    }

    @Test
    public void aFrameRateStoredWithAComma_isKept() {
        settings.global().edit().putString("custom_refresh_rate", "59,94").commit();
        settings.open();
        assertTrue(values("list_fps").contains("59.94"));
        assertEquals("59,94", settings.global().getString("custom_refresh_rate", null));
        settings.click("list_fps");
        choose(values("list_fps").indexOf("59.94"));
        assertEquals(59.94f, PreferenceConfiguration.readPreferences(settings.app).fps, 0.001f);
        // OK on what is there already
        settings.click("custom_refresh_rate");
        dialog().findViewById(R.id.op_input_ok).performClick();
        settle();
        assertEquals("59.94", settings.global().getString("custom_refresh_rate", null));
    }

    @Test
    public void aWrongNumber_saysWhatIsExpected() {
        settings.open();
        for (String key : new String[]{"edit_diy_bitrate", "custom_refresh_rate"}) {
            ShadowToast.reset();
            settings.click(key);
            type("1.2.3");
            assertEquals("Type a number above 0.", ShadowToast.getTextOfLatestToast());
        }
    }

    @Test
    public void aResolutionWithSpaces_isStoredWithoutThem() {
        settings.open();
        for (String typed : new String[]{"1600 x 900", " 1600x 900 ", "1600  x900"}) {
            settings.global().edit().remove("edit_diy_w_h").commit();
            settings.click("edit_diy_w_h");
            type(typed);
            assertEquals(typed, "1600x900", settings.global().getString("edit_diy_w_h", null));
            assertTrue(values("list_resolution").contains("1600x900"));
        }
        // The longest with spaces fits the field
        settings.click("edit_diy_w_h");
        type("10240 x 10240");
        assertEquals("10240x10240", settings.global().getString("edit_diy_w_h", null));
    }

    @Test
    public void aWrongResolution_saysHowToTypeIt() {
        settings.open();
        for (String bad : new String[]{"", "1920", "axb"}) {
            org.robolectric.shadows.ShadowToast.reset();
            settings.click("edit_diy_w_h");
            type(bad);
            assertEquals(bad, "Type it like this: 1920x1080.", org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        }
    }

    @Test
    public void customResolution_andRefreshRate_areChecked() {
        settings.open();
        for (String bad : new String[]{"", "1920", "0x900", "axb", "1x2x3"}) {
            settings.click("edit_diy_w_h");
            type(bad);
            assertEquals(bad, "1920x1080", settings.global().getString("edit_diy_w_h", null));
        }
        for (String bad : new String[]{"", "0", "."}) {
            settings.click("custom_refresh_rate");
            type(bad);
            assertEquals(bad, "59.94", settings.global().getString("custom_refresh_rate", null));
        }
        settings.click("custom_refresh_rate");
        type("71,5");
        assertEquals("71.5", settings.global().getString("custom_refresh_rate", null));
        assertTrue(values("list_fps").contains("71.5"));
        assertFalse("The one before is still there", values("list_fps").contains("59.94"));
    }

    @Test
    public void performanceLogging_switchedOff_deletesTheLog() {
        settings.global().edit().putBoolean("checkbox_enable_perf_overlay", true).putBoolean("checkbox_enable_perf_logging", false)
                .putString("performance_log", "x").commit();
        settings.open();
        settings.click("checkbox_enable_perf_logging");
        assertTrue(settings.global().contains("performance_log"));
        settings.click("checkbox_enable_perf_logging");
        assertFalse(settings.global().contains("performance_log"));
    }

    @Test
    public void hdr_needsAScreenWithHdr10_andIsOffOnTheOldShield() {
        ShadowDisplay display = Shadows.shadowOf(ShadowDisplay.getDefaultDisplay());
        display.setDisplayHdrCapabilities(Display.DEFAULT_DISPLAY, 1000, 500, 0, Display.HdrCapabilities.HDR_TYPE_HLG);
        settings.open();
        assertNull(settings.preference("checkbox_enable_hdr"));
        settings.close();

        display.setDisplayHdrCapabilities(Display.DEFAULT_DISPLAY, 1000, 500, 0, Display.HdrCapabilities.HDR_TYPE_HDR10);
        settings.open();
        assertTrue(settings.preference("checkbox_enable_hdr").isEnabled());
        settings.close();

        settings.global().edit().putBoolean("checkbox_enable_hdr", true).commit();
        ShadowBuild.setManufacturer("NVIDIA");
        ShadowBuild.setFingerprint("NVIDIA/x/PPR1.180610.011/4079208_2235.1395:user");
        settings.open();
        assertFalse(settings.preference("checkbox_enable_hdr").isEnabled());
        assertFalse(settings.global().getBoolean("checkbox_enable_hdr", true));
        assertTrue(settings.preference("checkbox_enable_hdr").getSummary().toString().contains("Update"));
    }

    @Test
    public void microphone_asksForPermission_andRemembersThatAcrossARestart() {
        settings.open();
        settings.click("checkbox_enable_microphone");
        assertFalse("Not before the answer", settings.global().getBoolean("checkbox_enable_microphone", false));
        assertEquals(Manifest.permission.RECORD_AUDIO,
                Shadows.shadowOf(settings.activity).getLastRequestedPermission().requestedPermissions[0]);
        settings.closeAndReopen();
        Shadows.shadowOf(settings.app).grantPermissions(Manifest.permission.RECORD_AUDIO);
        settings.fragment().onRequestPermissionsResult(1003, new String[]{Manifest.permission.RECORD_AUDIO},
                new int[]{PackageManager.PERMISSION_GRANTED});
        settle();
        assertTrue(settings.global().getBoolean("checkbox_enable_microphone", false));
        assertTrue(settings.preference("list_microphone_device").isEnabled());
    }

    @Test
    public void microphone_staysOffWhenRefused() {
        settings.open();
        settings.click("checkbox_enable_microphone");
        settings.fragment().onRequestPermissionsResult(1003, new String[]{Manifest.permission.RECORD_AUDIO},
                new int[]{PackageManager.PERMISSION_DENIED});
        settle();
        assertFalse(((CheckBoxPreference) settings.preference("checkbox_enable_microphone")).isChecked());
        assertFalse(settings.global().getBoolean("checkbox_enable_microphone", true));
    }

    @Test
    public void aMicrophoneThatIsGone_becomesTheDefault() {
        settings.global().edit().putString("list_microphone_device", "4711").commit();
        settings.open();
        assertEquals("0", settings.global().getString("list_microphone_device", null));
        assertEquals("0", values("list_microphone_device").get(0));
    }

    @Test
    public void microphoneLevel_keepsTheFocus_andLevelsDontMakeTheRowAgain() {
        settings.open();
        MicrophonePreviewPreference preview = (MicrophonePreviewPreference) settings.preference("microphone_preview");
        settings.row("microphone_preview").requestFocus();
        settle();
        preview.updatePreviewState("Listening", 0.1, true);
        settle();
        assertEquals("row microphone_preview", settings.focused());

        int[] changes = {0};
        settings.list().getAdapter().registerAdapterDataObserver(new androidx.recyclerview.widget.RecyclerView.AdapterDataObserver() {
            @Override
            public void onItemRangeChanged(int start, int count, Object payload) {
                changes[0]++;
            }
        });
        android.widget.ProgressBar bar = settings.focus().findViewById(R.id.microphone_preview_bar);
        for (int percent : new int[]{20, 75, 40}) {
            preview.updatePreviewState("Listening", percent / 100.0, true);
            assertEquals(percent, bar.getProgress());
            settle();
            assertEquals("row microphone_preview", settings.focused());
        }
        assertEquals("Levels made the row again", 0, changes[0]);

        preview.updatePreviewState("Listening", 0, false);
        settle();
        assertEquals("row microphone_preview", settings.focused());
        assertEquals(1, changes[0]);
        bar = settings.focus().findViewById(R.id.microphone_preview_bar);
        assertEquals(0, bar.getProgress());
        assertEquals(settings.activity.getColor(R.color.op_border_strong), bar.getProgressTintList().getDefaultColor());
        String summary = ((TextView) settings.focus().findViewById(android.R.id.summary)).getText().toString();
        assertTrue(summary, summary.endsWith(settings.activity.getString(R.string.microphone_preview_signal_missing)));
        settings.press(OK);
        assertEquals("row microphone_preview", settings.focused());
    }

    @Test
    public void anyRow_keepsTheFocus_whenItIsUpdated() {
        phone();
        settings.open();
        for (int group = 0; group < settings.groupNames().size(); group++) {
            settings.press(RIGHT);
            for (String key : settings.rowKeys()) {
                assertEquals("row " + key, settings.focused());
                for (int i = 0; i < 2; i++) {
                    settings.list().getAdapter().notifyItemChanged(settings.rowKeys().indexOf(key), settings.preference(key));
                    settle();
                    assertEquals("row " + key, settings.focused());
                }
                settings.press(DOWN);
            }
            settings.press(BACK);
            settings.press(DOWN);
        }
    }

    // Made again

    @Test
    public void madeAgain_itIsOnTheSameRow() {
        settings.open();
        settings.press(DOWN);
        settings.press(DOWN);
        settings.press(DOWN);
        settings.press(RIGHT);
        for (int i = 0; i < 9; i++) {
            settings.press(DOWN);
        }
        String row = settings.focused();
        assertTrue(row, row.startsWith("row "));
        settings.closeAndReopen();
        assertEquals(row, settings.focused());
        settings.press(BACK);
        assertEquals("group Controller", settings.focused());
        settings.closeAndReopen();
        assertEquals("group Controller", settings.focused());
        assertEquals("seekbar_deadzone", settings.rowKeys().get(0));
    }

    @Test
    public void fragments_canBeMadeByAndroid() throws Exception {
        assertNotNull(SettingsFragment.class.getConstructor().newInstance());
        assertNotNull(TextInputDialog.class.getConstructor().newInstance());
        assertNotNull(com.limelight.EditProfileActivity.ProfilePreferenceFragment.class.getConstructor().newInstance());
    }

    // Language

    @Test
    public void language_changesThisScreenAtOnce_onTheSameRow() throws Exception {
        settings.open();
        settings.click("list_languages");
        settings.row("list_languages").requestFocus();
        Activity before = settings.activity;
        choose(2);
        settle();
        settings.activity = settings.controller.get();
        assertNotSame("It wasn't made again", before, settings.activity);
        assertEquals("Immagine", settings.groupNames().get(0));
        assertEquals("Impostazioni", ((TextView) settings.activity.findViewById(R.id.op_settings_title)).getText().toString());
        assertEquals("row list_languages", settings.focused());
        assertEquals("Risoluzione", settings.preference("list_resolution").getTitle().toString());

        // The device turns, and Android puts its own language back
        turn("+land");
        assertEquals("Annulla", settings.activity.getString(R.string.settings_cancel));
        settings.closeAndReopen();
        assertEquals("Risoluzione", settings.preference("list_resolution").getTitle().toString());
    }

    private void turn(String qualifiers) throws Exception {
        RuntimeEnvironment.setQualifiers(qualifiers);
        Configuration config = new Configuration(settings.app.getResources().getConfiguration());
        AndroidResources.deviceIsNow(config, settings.activity);
        settle();
    }

    private static void screen(int width, int height, float refreshRate) {
        ShadowDisplayManager.setSupportedModes(Display.DEFAULT_DISPLAY, ShadowDisplayManager.ModeBuilder.modeBuilder(0)
                .setWidth(width).setHeight(height).setRefreshRate(refreshRate).build());
    }

    // Phone

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void phoneUpright_showsTheGroups_thenTheGroup() {
        settings = new SettingsBench(true);
        phone();
        settings.open();
        View groups = settings.activity.findViewById(R.id.op_settings_groups_scroller), rows = settings.activity.findViewById(R.id.op_settings_rows);
        TextView title = settings.activity.findViewById(R.id.op_settings_title);
        assertTrue(groups.isShown());
        assertFalse(rows.isShown());

        settings.groups().getChildAt(3).performClick();
        settle();
        assertFalse(groups.isShown());
        assertTrue(rows.isShown());
        assertEquals("Controller", title.getText().toString());
        assertEquals("seekbar_deadzone", settings.rowKeys().get(0));

        settings.closeAndReopen();
        assertTrue(settings.activity.findViewById(R.id.op_settings_rows).isShown());
        assertEquals("seekbar_deadzone", settings.rowKeys().get(0));

        settings.press(BACK);
        assertTrue(settings.activity.findViewById(R.id.op_settings_groups_scroller).isShown());
        assertEquals("Settings", ((TextView) settings.activity.findViewById(R.id.op_settings_title)).getText().toString());
        settings.press(BACK);
        assertTrue(settings.activity.isFinishing());
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void phoneUpright_worksWithArrowsToo() {
        phone();
        settings.open();
        assertEquals("group Picture", settings.focused());
        settings.press(DOWN);
        settings.press(OK);
        assertEquals("row list_audio_config", settings.focused());
        settings.press(LEFT);
        assertEquals("row list_audio_config", settings.focused());
        settings.press(BACK);
        assertEquals("group Sound and microphone", settings.focused());
        settings.press(RIGHT);
        assertEquals("row list_audio_config", settings.focused());
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void aTurnedPhone_putsThemSideBySide_andBack() throws Exception {
        settings = new SettingsBench(true);
        phone();
        settings.open();
        settings.groups().getChildAt(3).performClick();
        settle();
        turn("+w800dp-h360dp-land");
        assertTrue(settings.activity.findViewById(R.id.op_settings_groups_scroller).isShown());
        assertTrue(settings.activity.findViewById(R.id.op_settings_rows).isShown());
        assertTrue(settings.groups().getChildAt(3).isSelected());
        turn("+w360dp-h800dp-port");
        assertFalse(settings.activity.findViewById(R.id.op_settings_groups_scroller).isShown());
        assertEquals("seekbar_deadzone", settings.rowKeys().get(0));
    }
}
