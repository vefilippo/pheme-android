package com.limelight;

import static com.limelight.SettingsBench.choose;
import static com.limelight.SettingsBench.settle;
import static com.limelight.SettingsBench.type;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.TextView;

import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.TwoStatePreference;

import com.limelight.preferences.SettingsGroups;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** The profile editor: the rows of the settings, with a store of its own. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-land-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class EditProfileActivityTest {
    private static final int RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT, UP = KeyEvent.KEYCODE_DPAD_UP, DOWN = KeyEvent.KEYCODE_DPAD_DOWN;

    private SettingsBench editor;
    private SettingsProfile profile;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        ReflectionHelpers.setStaticField(ProfilesManager.class, "instance", null);
        editor = new SettingsBench(false);
        ProfilesManager.getInstance().load(editor.app);
        // What every start of the app does
        androidx.preference.PreferenceManager.setDefaultValues(editor.app, R.xml.preferences, true);
        com.limelight.preferences.PreferenceConfiguration.readPreferences(editor.app);
        editor.global().edit().putInt("seekbar_bitrate_kbps", 20000).commit();
        profile = new SettingsProfile(UUID.randomUUID(), "Sofa", 1, 1, new HashMap<>(editor.global().getAll()));
        ProfilesManager.getInstance().add(profile);
    }

    @After
    public void tearDown() {
        editor.close();
    }

    private void open(SettingsProfile which) {
        Intent intent = new Intent(editor.app, EditProfileActivity.class);
        if (which != null) {
            intent.putExtra("profileUuid", which.getUuid().toString());
        }
        editor.open(intent, EditProfileActivity.class);
    }

    private String title() {
        return ((TextView) editor.activity.findViewById(R.id.op_settings_title)).getText().toString();
    }

    private void save() {
        editor.activity.findViewById(R.id.op_settings_save).performClick();
        settle();
        assertTrue(editor.activity.isFinishing());
    }

    @Test
    public void anyRow_changesOnlyTheProfile() {
        Shadows.shadowOf(editor.app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true);
        Map<String, ?> before = new HashMap<>(editor.global().getAll());
        open(profile);
        for (SettingsGroups group : SettingsGroups.values()) {
            for (String key : group.keys) {
                Preference row = editor.preference(key);
                if (row == null || !row.isEnabled()) {
                    continue;
                }
                if (row instanceof TwoStatePreference) {
                    editor.click(key);
                } else if (row instanceof ListPreference) {
                    editor.click(key);
                    choose(((ListPreference) row).getEntries().length - 1);
                    if (SettingsBench.dialog() != null) {
                        SettingsBench.dialog().dismiss();
                    }
                } else if (row instanceof EditTextPreference) {
                    editor.click(key);
                    type(key.equals("edit_diy_w_h") ? "1600x900" : "48");
                } else if (key.startsWith("seekbar")) {
                    editor.row(key).requestFocus();
                    editor.press(KeyEvent.KEYCODE_DPAD_LEFT);
                }
            }
        }
        assertEquals(before, editor.global().getAll());
        assertEquals("Not before Save", before, new HashMap<>(profile.getOptions()));
        save();
        assertEquals(before, editor.global().getAll());
        assertEquals("48", profile.getOptions().get("custom_refresh_rate"));
        assertEquals("1600x900", profile.getOptions().get("edit_diy_w_h"));
        assertFalse(before.equals(profile.getOptions()));
    }

    @Test
    public void slider_changesTheProfile() {
        open(profile);
        editor.row("seekbar_bitrate_kbps").requestFocus();
        editor.press(RIGHT);
        assertEquals("21 Mbps", editor.value("seekbar_bitrate_kbps"));
        assertEquals(20000, editor.global().getInt("seekbar_bitrate_kbps", 0));
        save();
        assertEquals(21000, profile.getOptions().get("seekbar_bitrate_kbps"));
    }

    @Test
    public void unlock_looksAtTheProfile_notAtTheGlobalSetting() {
        open(profile);
        assertFalse(offers120());
        editor.click("checkbox_unlock_fps");
        assertTrue(offers120());
        assertFalse(editor.global().getBoolean("checkbox_unlock_fps", false));
    }

    private boolean offers120() {
        return ((ListPreference) editor.preference("list_fps")).findIndexOfValue("120") >= 0;
    }

    @Test
    public void madeAgain_theChangesAreStillThere() {
        open(profile);
        editor.press(DOWN);
        editor.press(DOWN);
        editor.press(DOWN);
        editor.press(RIGHT);
        editor.press(DOWN);
        editor.press(KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("row checkbox_multi_controller", editor.focused());
        editor.closeAndReopen();
        assertEquals("row checkbox_multi_controller", editor.focused());
        assertFalse(((TwoStatePreference) editor.preference("checkbox_multi_controller")).isChecked());
        assertEquals("Profile: Sofa", title());
        assertEquals(true, profile.getOptions().get("checkbox_multi_controller"));
        save();
        assertEquals(false, profile.getOptions().get("checkbox_multi_controller"));
        assertTrue(editor.global().getBoolean("checkbox_multi_controller", false));
    }

    @Test
    public void newProfile_keepsItsNameAndChanges_andIsAddedOnSave() {
        open(null);
        assertEquals("New profile", title());
        editor.activity.findViewById(R.id.op_settings_rename).performClick();
        settle();
        type("  Bedroom ");
        assertEquals("Profile: Bedroom", title());
        editor.click("checkbox_multi_controller");
        editor.closeAndReopen();
        assertEquals("Profile: Bedroom", title());
        assertEquals(1, ProfilesManager.getInstance().getProfiles().size());
        save();
        SettingsProfile added = ProfilesManager.getInstance().getProfiles().get(1);
        assertEquals("Bedroom", added.getName());
        assertEquals(false, added.getOptions().get("checkbox_multi_controller"));
    }

    @Test
    public void thePerformanceLog_isNotInTheSavedState_andIsNotLost() {
        profile.getOptions().put("performance_log", "a very long log");
        open(profile);
        Bundle state = new Bundle();
        editor.controller.saveInstanceState(state);
        android.os.Parcel parcel = android.os.Parcel.obtain();
        parcel.writeBundle(state);
        String bytes = new String(parcel.marshall(), java.nio.charset.StandardCharsets.ISO_8859_1).replace("\0", "");
        parcel.recycle();
        assertTrue("The options aren't readable here", bytes.contains("checkbox_multi_controller"));
        assertFalse(bytes.contains("a very long log"));
        editor.closeAndReopen();
        save();
        assertEquals("a very long log", profile.getOptions().get("performance_log"));
    }

    @Test
    public void rename_needsAName() {
        open(profile);
        editor.activity.findViewById(R.id.op_settings_rename).performClick();
        settle();
        type("   ");
        assertEquals("Sofa", profile.getName());
        editor.activity.findViewById(R.id.op_settings_rename).performClick();
        settle();
        type("Den");
        assertEquals("Den", profile.getName());
        assertEquals("Profile: Den", title());
    }

    @Test
    public void buttons_areReachedWithUp_fromGroupsAndRows() {
        open(profile);
        assertEquals("group Picture", editor.focused());
        editor.press(UP);
        assertEquals("button Rename", editor.focused());
        editor.press(RIGHT);
        assertEquals("button Save", editor.focused());
        editor.press(DOWN);
        assertEquals("group Picture", editor.focused());
        editor.press(RIGHT);
        editor.press(UP);
        assertEquals("button Rename", editor.focused());
    }

    @Test
    public void rowsThatCantBePerProfile_areLeftOut() {
        Shadows.shadowOf(editor.app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true);
        open(profile);
        for (String key : new String[]{"option_reset_osc_preference", "import_keyboard_file", "export_keyboard_file",
                "import_special_button_file", "option_help_custom_keys"}) {
            assertNull(key, editor.preference(key));
        }
        assertTrue(editor.preference("option_reset_osc") != null);
    }

    @Test
    public void onlyWhatDiffers_hasAStar_alsoAfterThePhoneWasRestarted() {
        profile.getOptions().put("seekbar_bitrate_kbps", 30000);
        ProfilesManager.getInstance().update(profile);
        // From the file, every number is a Double
        ReflectionHelpers.setStaticField(ProfilesManager.class, "instance", null);
        ProfilesManager.getInstance().load(editor.app);
        open(ProfilesManager.getInstance().getProfiles().get(0));
        assertTrue(editor.preference("seekbar_bitrate_kbps").getTitle().toString().startsWith("*"));
        assertEquals("30 Mbps", editor.value("seekbar_bitrate_kbps"));
        assertFalse(editor.preference("seekbar_deadzone").getTitle().toString().startsWith("*"));
        assertFalse(editor.preference("list_fps").getTitle().toString().startsWith("*"));
    }

    @Test
    public void aProfileThatIsGone_closesTheEditor_alsoWhenMadeAgain() {
        open(profile);
        Bundle state = new Bundle();
        editor.controller.pause().stop().saveInstanceState(state).destroy();
        ProfilesManager.getInstance().delete(profile.getUuid());
        Intent intent = new Intent(editor.app, EditProfileActivity.class).putExtra("profileUuid", profile.getUuid().toString());
        assertTrue(Robolectric.buildActivity(EditProfileActivity.class, intent).create(state).get().isFinishing());
    }
}
