package com.limelight.preferences;

import android.content.Context;
import android.content.res.Configuration;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.os.ConfigurationCompat;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.limelight.R;

import java.util.Locale;

/** A number: left and right change it, and on a touchscreen a bar can be dragged. */
public class SeekBarPreference extends Preference {
    private static final String ANDROID_SCHEMA_URL = "http://schemas.android.com/apk/res/android";
    private static final String SEEKBAR_SCHEMA_URL = "http://schemas.moonlight-stream.com/apk/res/seekbar";

    private final String suffix;
    private final int defaultValue;
    private final int divisor;
    private final SliderSteps steps;

    public SeekBarPreference(Context context, AttributeSet attrs) {
        super(context, attrs);

        int suffixId = attrs.getAttributeResourceValue(ANDROID_SCHEMA_URL, "text", 0);
        suffix = suffixId == 0 ? attrs.getAttributeValue(ANDROID_SCHEMA_URL, "text") : context.getString(suffixId);

        defaultValue = attrs.getAttributeIntValue(ANDROID_SCHEMA_URL, "defaultValue", PreferenceConfiguration.getDefaultBitrate(context));
        divisor = attrs.getAttributeIntValue(SEEKBAR_SCHEMA_URL, "divisor", 1);
        steps = new SliderSteps(
                attrs.getAttributeIntValue(SEEKBAR_SCHEMA_URL, "min", 1),
                attrs.getAttributeIntValue(ANDROID_SCHEMA_URL, "max", 100),
                attrs.getAttributeIntValue(SEEKBAR_SCHEMA_URL, "step", 1),
                attrs.getAttributeIntValue(SEEKBAR_SCHEMA_URL, "keyStep", 0));
    }

    int getValue() {
        return getPersistedInt(defaultValue);
    }

    private void setValue(int value) {
        if (isEnabled() && value != getValue() && callChangeListener(value)) {
            persistInt(value);
            notifyChanged();
        }
    }

    /** Something else has stored a value for this row. */
    void onStoredElsewhere() {
        notifyChanged();
    }

    String describe(int value) {
        String number;
        if (divisor != 1) {
            Configuration config = getContext().getResources().getConfiguration();
            Locale locale = ConfigurationCompat.getLocales(config).get(0);
            number = String.format(locale, value % divisor == 0 ? "%.0f" : "%.1f", value / (float) divisor);
        } else {
            number = String.valueOf(value);
        }
        return suffix == null ? number : number + (suffix.length() > 1 ? " " : "") + suffix;
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        TextView text = (TextView) holder.findViewById(R.id.op_settings_value);
        SettingsRows.showValue(text, describe(getValue()), true);

        holder.itemView.setOnKeyListener((v, key, event) -> {
            // Switched off, it leaves the arrows to the page, like any other row
            if (!isEnabled() || (key != KeyEvent.KEYCODE_DPAD_LEFT && key != KeyEvent.KEYCODE_DPAD_RIGHT)) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                setValue(steps.press(getValue(), key == KeyEvent.KEYCODE_DPAD_RIGHT, event.getRepeatCount()));
            }
            return true;
        });

        // Without a touchscreen there is no bar, but there may be a mouse
        holder.itemView.setOnClickListener(v -> {
            int side = ((SettingsRow) v).takeClickedSide();
            if (side != 0) {
                setValue(steps.press(getValue(), side > 0, 0));
            }
        });

        SeekBar bar = (SeekBar) holder.findViewById(R.id.op_settings_slider);
        bar.setOnSeekBarChangeListener(null);
        bar.setMax(steps.max - steps.min);
        bar.setProgress(steps.within(getValue()) - steps.min);
        bar.setContentDescription(getTitle());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging, moved;

            @Override
            public void onProgressChanged(SeekBar seekBar, int position, boolean fromUser) {
                if (!fromUser) {
                    return;
                }
                moved = true;
                SettingsRows.showValue(text, describe(steps.drag(position)), true);
                if (!dragging) {
                    // A screen reader moves it without touching it
                    setValue(steps.drag(position));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                dragging = true;
                moved = false;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                dragging = false;
                if (moved) {
                    setValue(steps.drag(seekBar.getProgress()));
                }
            }
        });
    }
}
