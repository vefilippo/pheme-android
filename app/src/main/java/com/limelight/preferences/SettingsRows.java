package com.limelight.preferences;

import android.content.Context;
import android.graphics.Rect;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceGroupAdapter;
import androidx.preference.PreferenceViewHolder;
import androidx.preference.TwoStatePreference;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.R;
import com.limelight.voicetyping.VoiceTypingConfig;

/** The rows of the settings in our look, with what is chosen on the right. */
final class SettingsRows extends PreferenceGroupAdapter implements SettingsPage.Rows {
    private static final String SECRET = "••••••";
    /** Groups are changed often, and their rows look alike: keep enough of each kind for a whole screen. */
    private static final int KEPT_PER_TYPE = 12;

    @Nullable
    private RecyclerView list;

    SettingsRows(PreferenceGroup screen) {
        super(screen);
    }

    /** Gives a setting the layout for its kind. Before it gets a view. */
    static void dress(Preference row) {
        row.setLayoutResource(row instanceof SeekBarPreference ? R.layout.op_settings_row_slider : R.layout.op_settings_row);
        row.setSingleLineTitle(false);
        // Android's way of switching a row off takes the focus from it too. SettingsRow has its own.
        row.setShouldDisableView(false);
        if (row instanceof TwoStatePreference) {
            row.setWidgetLayoutResource(R.layout.op_settings_switch);
        } else if (row instanceof ListPreference || row instanceof EditTextPreference || row instanceof SeekBarPreference) {
            row.setWidgetLayoutResource(R.layout.op_settings_value);
        }
    }

    /** @param bothWays left and right change it. Otherwise it opens something. */
    static void showValue(TextView view, @Nullable CharSequence value, boolean bothWays) {
        String text = TextUtils.isEmpty(value) ? "" : value.toString();
        // The space before the arrow doesn't break, so the arrow is never alone on a line
        view.setText(bothWays ? "‹\u00a0" + text + "\u00a0›" : text.isEmpty() ? "›" : text + "\u00a0›");
        view.setContentDescription(text);
    }

    @Nullable
    private static CharSequence valueOf(Preference row) {
        if (row instanceof ListPreference) {
            // What is stored may not be on offer on this device
            CharSequence name = ((ListPreference) row).getEntry();
            return name != null ? name : ((ListPreference) row).getValue();
        }
        String text = ((EditTextPreference) row).getText();
        return VoiceTypingConfig.KEY_SERVER_TOKEN.equals(row.getKey()) && !TextUtils.isEmpty(text) ? SECRET : text;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        list = recyclerView;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        list = null;
    }

    @NonNull
    @Override
    public PreferenceViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (list != null) {
            list.getRecycledViewPool().setMaxRecycledViews(viewType, KEPT_PER_TYPE);
        }
        return super.onCreateViewHolder(parent, viewType);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder, int position) {
        super.onBindViewHolder(holder, position);
        Preference row = getItem(position);
        ((SettingsRow) holder.itemView).setOff(!row.isEnabled());
        if (row instanceof ListPreference || row instanceof EditTextPreference) {
            showValue((TextView) holder.findViewById(R.id.op_settings_value), valueOf(row), false);
        }
    }

    @Nullable
    @Override
    public String keyAt(int position) {
        Preference row = position < 0 ? null : getItem(position);
        return row == null ? null : row.getKey();
    }

    @Override
    public int positionOf(String key) {
        return getPreferenceAdapterPosition(key);
    }

    /** Goes to the focused row at once: Android's own move takes too long. */
    static final class Layout extends LinearLayoutManager {
        Layout(Context context) {
            super(context);
        }

        @Override
        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child, @NonNull Rect rect,
                                                     boolean immediate, boolean focusedChildVisible) {
            return super.requestChildRectangleOnScreen(parent, child, rect, true, focusedChildVisible);
        }
    }
}
