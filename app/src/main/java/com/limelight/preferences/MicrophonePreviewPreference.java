package com.limelight.preferences;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.widget.ProgressBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.limelight.R;

/**
 * Shows how loud the microphone is. A new level comes about every 50 ms, so it goes straight to the bar; only another text
 * makes the row again. Don't make this not selectable: Android then takes the focus from the row each time it is made again.
 */
public class MicrophonePreviewPreference extends Preference {
    private int levelPercent;
    private boolean signalDetected;
    /** The one that was filled last. No other setting uses its row. */
    @Nullable
    private ProgressBar bar;

    public MicrophonePreviewPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public MicrophonePreviewPreference(Context context) {
        super(context);
        init();
    }

    private void init() {
        setWidgetLayoutResource(R.layout.preference_microphone_preview_widget);
        setSummary(R.string.microphone_preview_inactive);
    }

    public void updatePreviewState(String status, double level, boolean detected) {
        levelPercent = Math.max(0, Math.min(100, (int) Math.round(level * 100.0)));
        signalDetected = detected;
        // Does nothing if the text is the same
        setSummary(status + "\n" + getContext().getString(
                detected ? R.string.microphone_preview_signal_detected :
                        R.string.microphone_preview_signal_missing));
        if (bar != null) {
            bar.setProgress(levelPercent);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);

        bar = (ProgressBar) holder.findViewById(R.id.microphone_preview_bar);
        if (bar != null) {
            bar.setProgress(levelPercent);
            bar.setProgressTintList(ColorStateList.valueOf(ContextCompat.getColor(getContext(),
                    signalDetected ? R.color.op_accent : R.color.op_border_strong)));
        }
    }
}
