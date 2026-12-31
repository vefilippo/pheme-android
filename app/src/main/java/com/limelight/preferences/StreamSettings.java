package com.limelight.preferences;

import android.os.Bundle;

import androidx.annotation.Nullable;

import com.limelight.R;

/** The settings. */
public class StreamSettings extends SettingsScreen {
    private String language;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        // The label in the manifest is in the device's language
        setTitle(R.string.home_settings);
        language = PreferenceConfiguration.readPreferences(this).language;
        setPage(R.layout.activity_stream_settings, R.id.stream_settings, SettingsFragment.class, state != null);
    }

    /** This screen changes at once. The one behind it looks for itself when it is seen again. */
    @Override
    protected void onLanguagePicked() {
        // The active profile can have a language of its own
        if (!PreferenceConfiguration.readPreferences(this).language.equals(language)) {
            recreate();
        }
    }
}
