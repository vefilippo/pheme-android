package com.limelight.preferences;

import android.content.Context;
import android.util.AttributeSet;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.DialogPreference;

import com.limelight.R;
import com.limelight.ui.kit.ShortMessage;

/** A row that puts a saved layout back to how it was at first, after a question. */
public abstract class ResetPreference extends DialogPreference {
    ResetPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    /** The name of the preferences file that holds the layout. */
    abstract String layoutFile();

    void reset() {
        getContext().getSharedPreferences(layoutFile(), Context.MODE_PRIVATE).edit().clear().apply();
        ShortMessage.show(getContext(), R.string.toast_reset_osc_success, false);
    }
}
