package com.limelight.preferences;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.limelight.binding.input.virtual_controller.VirtualControllerConfigurationLoader;

/** The layout of the on-screen gamepad. */
public class ResetGamepadPreference extends ResetPreference {
    public ResetGamepadPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    String layoutFile() {
        return VirtualControllerConfigurationLoader.OSC_PREFERENCE;
    }
}
