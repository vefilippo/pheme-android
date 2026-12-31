package com.limelight;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceManager;

import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.preferences.SettingsFragment;
import com.limelight.preferences.SettingsPage;
import com.limelight.preferences.SettingsScreen;
import com.limelight.preferences.TextInputDialog;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.PerformanceDataTracker;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The settings of one profile. Nothing is stored before Save; until then the changes live in this screen. */
public class EditProfileActivity extends SettingsScreen {
    private static final String NAME_REQUEST = "profile_name";
    private static final String STATE_OPTIONS = "profile_options";
    private static final String STATE_NAME = "profile_name";

    private SettingsProfile currentProfile;
    private InMemorySharedPreferences inMemoryPrefs;
    private String pendingProfileName; // Holds new name for unsaved profiles

    @Override
    protected void onCreate(@Nullable Bundle state) {
        // Before super.onCreate(): a fragment from before is made in there, and reads the profile
        boolean found = openProfile(getIntent().getStringExtra("profileUuid"), state);
        super.onCreate(state);
        if (!found) {
            ShortMessage.show(this, R.string.profile_manager_profile_not_found, false);
            finish();
            return;
        }
        showName();
        getSupportFragmentManager().setFragmentResultListener(NAME_REQUEST, this,
                (request, result) -> rename(result.getString(TextInputDialog.TEXT, "").trim()));
        setPage(R.layout.activity_edit_profile, R.id.preferences_container, ProfilePreferenceFragment.class, state != null);
    }

    /** @return false if there is no such profile any more. Then there are no options either. */
    private boolean openProfile(@Nullable String uuid, @Nullable Bundle state) {
        Map<String, ?> options = null;
        if (uuid == null) {
            options = PreferenceManager.getDefaultSharedPreferences(this).getAll();
        } else {
            for (SettingsProfile profile : ProfilesManager.getInstance().getProfiles()) {
                if (profile.getUuid().toString().equals(uuid)) {
                    currentProfile = profile;
                    options = profile.getOptions();
                    break;
                }
            }
        }
        if (state != null) {
            pendingProfileName = state.getString(STATE_NAME);
            @SuppressWarnings("unchecked")
            Map<String, Object> edited = (Map<String, Object>) state.getSerializable(STATE_OPTIONS);
            if (edited != null) {
                Object log = options == null ? null : options.get(PerformanceDataTracker.PREF_KEY_LOG);
                if (log != null) {
                    edited.put(PerformanceDataTracker.PREF_KEY_LOG, log);
                }
                options = edited;
            }
        }
        inMemoryPrefs = new InMemorySharedPreferences(options);
        return uuid == null || currentProfile != null;
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        HashMap<String, Object> edited = new HashMap<>(inMemoryPrefs.getAll());
        // It can be longer than Android lets a state be, and nothing here changes it
        edited.remove(PerformanceDataTracker.PREF_KEY_LOG);
        out.putSerializable(STATE_OPTIONS, edited);
        out.putString(STATE_NAME, pendingProfileName);
    }

    private void showName() {
        String name = currentProfile != null ? currentProfile.getName() : pendingProfileName;
        setTitle(name == null ? getString(R.string.settings_profile_new) : getString(R.string.settings_profile_title, name));
    }

    void saveProfile() {
        // Get the profile options from our in-memory prefs
        Map<String, Object> profileOptions = new HashMap<>(inMemoryPrefs.getAll());

        String displayName;

        if (currentProfile != null) {
            // Update existing profile
            currentProfile.setOptions(profileOptions);
            currentProfile.setModifiedUtc(System.currentTimeMillis());
            displayName = currentProfile.getName();
            ProfilesManager.getInstance().update(currentProfile);
        } else {
            // Create new profile
            String profileName = pendingProfileName != null ? pendingProfileName.trim() : null;
            if (profileName == null || profileName.isEmpty()) {
                profileName = getString(R.string.profile_manager_profile) + (ProfilesManager.getInstance().getProfiles().size() + 1);
            }
            long now = System.currentTimeMillis();
            SettingsProfile newProfile = new SettingsProfile(
                UUID.randomUUID(),
                profileName,
                now,
                now,
                profileOptions
            );
            displayName = profileName;
            ProfilesManager.getInstance().add(newProfile);
        }

        if (ProfilesManager.getInstance().save(this)) {
            ShortMessage.show(this, getString(R.string.profile_manager_profile_saved, displayName), false);
        } else {
            ShortMessage.show(this, R.string.profile_manager_failed_to_save, true);
        }

        finish();
    }

    void askName() {
        String name = currentProfile != null ? currentProfile.getName() : pendingProfileName;
        TextInputDialog.show(getSupportFragmentManager(), NAME_REQUEST, null, getString(R.string.settings_profile_name), null,
                name, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0);
    }

    private void rename(String newName) {
        if (newName.isEmpty()) {
            ShortMessage.show(this, R.string.profile_manager_name_cannot_be_blank, false);
            return;
        }
        if (currentProfile != null) {
            currentProfile.setName(newName);
            currentProfile.setModifiedUtc(System.currentTimeMillis());
            ProfilesManager.getInstance().update(currentProfile);
        } else {
            pendingProfileName = newName;
        }
        showName();
        SettingsFragment page = getSettings();
        if (page != null && page.getView() != null) {
            ((ProfilePreferenceFragment) page).showTitle();
        }
    }

    public SharedPreferences getInMemoryPrefs() {
        return inMemoryPrefs;
    }

    public static class ProfilePreferenceFragment extends SettingsFragment {
        private static class InMemoryPreferenceDataStore extends androidx.preference.PreferenceDataStore {
            private final SharedPreferences prefs;
            InMemoryPreferenceDataStore(SharedPreferences prefs) {
                this.prefs = prefs;
            }
            @Override public void putString(String key, String value) { prefs.edit().putString(key, value).apply(); }
            @Override public void putStringSet(String key, java.util.Set<String> values) { prefs.edit().putStringSet(key, values).apply(); }
            @Override public void putInt(String key, int value) { prefs.edit().putInt(key, value).apply(); }
            @Override public void putBoolean(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
            @Override public void putFloat(String key, float value) { prefs.edit().putFloat(key, value).apply(); }
            @Override public void putLong(String key, long value) { prefs.edit().putLong(key, value).apply(); }

            @Override public String getString(String key, String defValue) { return prefs.getString(key, defValue); }
            @Override public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) { return prefs.getStringSet(key, defValues); }
            @Override public int getInt(String key, int defValue) {
                Object value = prefs.getAll().get(key);
                if (value instanceof Number) {
                    return ((Number) value).intValue();
                }
                return defValue;
            }
            @Override public boolean getBoolean(String key, boolean defValue) { return prefs.getBoolean(key, defValue); }
            @Override public float getFloat(String key, float defValue) { return prefs.getFloat(key, defValue); }
            @Override public long getLong(String key, long defValue) {
                Object value = prefs.getAll().get(key);
                if (value instanceof Number) {
                    return ((Number) value).longValue();
                }
                return defValue;
            }

            public SharedPreferences getPrefs() {
                return prefs;
            }
        }

        private static Map<String, Object> diff(Map<String, ?> target, Map<String, ?> newPrefs) {
            Map<String, Object> patch = new HashMap<>();
            for (Map.Entry<String, ?> entry : target.entrySet()) {
                String k = entry.getKey();
                Object v = entry.getValue();
                if (newPrefs.containsKey(k)) {
                    Object def = newPrefs.get(k);
                    if (!same(v, def)) {
                        patch.put(k, v);
                    }
                } else {
                    // unknown key, include
                    patch.put(k, v);
                }
            }
            return patch;
        }

        /** A profile that was read from its file has every number as a Double. */
        @VisibleForTesting
        static boolean same(@Nullable Object a, @Nullable Object b) {
            if (a instanceof Number && b instanceof Number) {
                return ((Number) a).doubleValue() == ((Number) b).doubleValue();
            }
            return a != null && a.equals(b);
        }

        public ProfilePreferenceFragment() {}

        private EditProfileActivity editor() {
            return (EditProfileActivity) requireActivity();
        }

        @Override
        protected SharedPreferences getPrefs() {
            return editor().getInMemoryPrefs();
        }

        @Override
        protected CharSequence getPageTitle() {
            return editor().getTitle();
        }

        /** What counts is the profile being edited, not the active one. */
        @Override
        protected boolean unlocksFrameRates(PreferenceConfiguration own) {
            return own.unlockFps;
        }

        void showTitle() {
            ((SettingsPage) requireView()).setTitle(getPageTitle());
        }

        // FIXME:
        // We can't separate keyboard files and special button files in profiles
        // Shitty code written by previous implementations, too much to fix
        // Hide the import options for now
        @Override
        protected List<String> hiddenRows() {
            return Arrays.asList("option_reset_osc_preference", "import_keyboard_file", "export_keyboard_file",
                    "import_special_button_file", "option_help_custom_keys");
        }

        @Override
        public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
            super.onViewCreated(view, state);
            view.findViewById(R.id.op_settings_buttons).setVisibility(View.VISIBLE);
            button(view, R.id.op_settings_rename, () -> editor().askName());
            button(view, R.id.op_settings_save, () -> editor().saveProfile());
        }

        private static void button(View page, int id, Runnable action) {
            View button = page.findViewById(id);
            FocusOutline.apply(button, R.drawable.op_focus_pill);
            button.setOnClickListener(v -> action.run());
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            SharedPreferences memPrefs = getPrefs();
            // Route preference storage to in-memory prefs
            getPreferenceManager().setPreferenceDataStore(new InMemoryPreferenceDataStore(memPrefs));

            super.onCreatePreferences(savedInstanceState, rootKey);

            // Highlight changed preferences
            Map<String, ?> patch = diff(PreferenceManager.getDefaultSharedPreferences(requireContext()).getAll(),
                    memPrefs.getAll());
            highlightPreferences(getPreferenceScreen(), patch.keySet());
        }

        private void highlightPreferences(Preference pref, java.util.Set<String> changedKeys) {
            if (pref == null) return;

            if (pref instanceof PreferenceGroup) {
                androidx.preference.PreferenceGroup group = (androidx.preference.PreferenceGroup) pref;
                for (int i = 0; i < group.getPreferenceCount(); i++) {
                    highlightPreferences(group.getPreference(i), changedKeys);
                }
            } else {
                String key = pref.getKey();
                if (key != null && changedKeys.contains(key)) {
                    pref.setTitle("*" + pref.getTitle());
                }
            }
        }
    }

    /**
     * Simple in-memory SharedPreferences implementation for profile editing
     */
    static class InMemorySharedPreferences implements SharedPreferences {
        private final Map<String, Object> values;

        public InMemorySharedPreferences(Map<String, ?> initialValues) {
            this.values = new HashMap<>(initialValues != null ? initialValues : new HashMap<>());
        }

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<>(values);
        }

        @Override
        public String getString(String key, String defValue) {
            Object value = values.get(key);
            return value instanceof String ? (String) value : defValue;
        }

        @Override
        public int getInt(String key, int defValue) {
            Object value = values.get(key);
            if (value instanceof Number) {
                return ((Number) value).intValue();
            }
            return defValue;
        }

        @Override
        public long getLong(String key, long defValue) {
            Object value = values.get(key);
            if (value instanceof Number) {
                return ((Number) value).longValue();
            }
            return defValue;
        }

        @Override
        public float getFloat(String key, float defValue) {
            Object value = values.get(key);
            return value instanceof Float ? (Float) value : defValue;
        }

        @Override
        public boolean getBoolean(String key, boolean defValue) {
            Object value = values.get(key);
            return value instanceof Boolean ? (Boolean) value : defValue;
        }

        @Override
        public java.util.Set<String> getStringSet(String key, java.util.Set<String> defValues) {
            Object value = values.get(key);
            return value instanceof java.util.Set ? (java.util.Set<String>) value : defValues;
        }

        @Override
        public boolean contains(String key) {
            return values.containsKey(key);
        }

        @Override
        public Editor edit() {
            return new InMemoryEditor();
        }

        @Override
        public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        @Override
        public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) {
        }

        private class InMemoryEditor implements Editor {
            private final Map<String, Object> changes = new HashMap<>();

            @Override
            public Editor putString(String key, String value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putInt(String key, int value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putLong(String key, long value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putFloat(String key, float value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putBoolean(String key, boolean value) {
                changes.put(key, value);
                return this;
            }

            @Override
            public Editor putStringSet(String key, java.util.Set<String> values) {
                changes.put(key, values);
                return this;
            }

            @Override
            public Editor remove(String key) {
                changes.put(key, null);
                return this;
            }

            @Override
            public Editor clear() {
                values.clear();
                return this;
            }

            @Override
            public boolean commit() {
                apply();
                return true;
            }

            @Override
            public void apply() {
                for (Map.Entry<String, Object> entry : changes.entrySet()) {
                    if (entry.getValue() == null) {
                        values.remove(entry.getKey());
                    } else {
                        values.put(entry.getKey(), entry.getValue());
                    }
                }
                changes.clear();
            }
        }
    }
}
