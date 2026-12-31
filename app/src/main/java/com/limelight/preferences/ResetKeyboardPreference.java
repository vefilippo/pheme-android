package com.limelight.preferences;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import com.limelight.binding.input.virtual_controller.keyboard.KeyBoardControllerConfigurationLoader;

/** The layout of the virtual keys: the one in use, which a stream takes from the global settings, never from a profile. */
public class ResetKeyboardPreference extends ResetPreference {
    public ResetKeyboardPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    String layoutFile() {
        return PreferenceManager.getDefaultSharedPreferences(getContext()).getString(
                KeyBoardControllerConfigurationLoader.OSC_PREFERENCE, KeyBoardControllerConfigurationLoader.OSC_PREFERENCE_VALUE);
    }
}
