package com.limelight;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.app.UiModeManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;
import android.os.Parcel;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.preferences.StreamSettings;

import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** Opens the settings or the profile editor in a test, and presses keys there. */
public class SettingsBench {
    public final Application app = ApplicationProvider.getApplicationContext();
    public ActivityController<? extends Activity> controller;
    public Activity activity;
    private Intent intent;

    public SettingsBench(boolean touch) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(touch);
        app.getSharedPreferences("GlPreferences", 0).edit().putString("Renderer", "TestRenderer").commit();
        int mode = app.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK;
        Shadows.shadowOf((UiModeManager) app.getSystemService(Context.UI_MODE_SERVICE)).setCurrentModeType(mode);
    }

    public SharedPreferences global() {
        return PreferenceManager.getDefaultSharedPreferences(app);
    }

    public SettingsBench open() {
        return open(new Intent(app, StreamSettings.class), StreamSettings.class);
    }

    public SettingsBench open(Intent intent, Class<? extends Activity> type) {
        this.intent = intent;
        controller = Robolectric.buildActivity(type, intent).setup();
        activity = controller.get();
        settle();
        return this;
    }

    /** What "don't keep activities" does: nothing is left but the saved state, and that goes through bytes. */
    public void closeAndReopen() {
        Bundle state = new Bundle();
        Class<? extends Activity> type = activity.getClass();
        controller.pause().stop().saveInstanceState(state).destroy();
        Parcel parcel = Parcel.obtain();
        parcel.writeBundle(state);
        parcel.setDataPosition(0);
        Bundle read = parcel.readBundle(getClass().getClassLoader());
        parcel.recycle();
        controller = Robolectric.buildActivity(type, intent).setup(read);
        activity = controller.get();
        settle();
    }

    public void close() {
        if (controller != null && !activity.isDestroyed()) {
            controller.pause().stop().destroy();
        }
    }

    public static void settle() {
        for (int i = 0; i < 4; i++) {
            ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
    }

    public PreferenceFragmentCompat fragment() {
        return (PreferenceFragmentCompat) ((androidx.fragment.app.FragmentActivity) activity).getSupportFragmentManager()
                .findFragmentById(activity instanceof StreamSettings ? R.id.stream_settings : R.id.preferences_container);
    }

    public Preference preference(String key) {
        return fragment().findPreference(key);
    }

    public RecyclerView list() {
        return fragment().getListView();
    }

    public ViewGroup groups() {
        return activity.findViewById(R.id.op_settings_groups);
    }

    public List<String> groupNames() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < groups().getChildCount(); i++) {
            names.add(((TextView) groups().getChildAt(i)).getText().toString());
        }
        return names;
    }

    /** The keys of the rows in the list, with those that would need scrolling. */
    public List<String> rowKeys() {
        List<String> keys = new ArrayList<>();
        androidx.preference.PreferenceGroupAdapter adapter = (androidx.preference.PreferenceGroupAdapter) list().getAdapter();
        for (int i = 0; i < adapter.getItemCount(); i++) {
            keys.add(adapter.getItem(i).getKey());
        }
        return keys;
    }

    /** Shows the row's group and scrolls to it. */
    public View row(String key) {
        for (int i = 0; i < groups().getChildCount() && !(rowKeys().contains(key) && list().isShown()); i++) {
            groups().getChildAt(i).performClick();
            settle();
        }
        int position = rowKeys().indexOf(key);
        assertTrue(key + " is in no group", position >= 0);
        if (list().findViewHolderForAdapterPosition(position) == null) {
            list().scrollToPosition(position);
            settle();
        }
        RecyclerView.ViewHolder holder = list().findViewHolderForAdapterPosition(position);
        assertNotNull(key, holder);
        return holder.itemView;
    }

    public void click(String key) {
        row(key).performClick();
        settle();
    }

    public String value(String key) {
        View value = row(key).findViewById(R.id.op_settings_value);
        return value == null ? null : value.getContentDescription().toString();
    }

    public View focus() {
        return activity.getWindow().getDecorView().findFocus();
    }

    /** What has the focus: "group Picture", "row list_fps", "button Save", or "nothing". */
    public String focused() {
        View focus = focus();
        if (focus == null) {
            return "nothing";
        }
        if (focus.getParent() == groups()) {
            return "group " + ((TextView) focus).getText();
        }
        RecyclerView.ViewHolder holder = list().findContainingViewHolder(focus);
        if (holder != null) {
            return "row " + rowKeys().get(holder.getBindingAdapterPosition());
        }
        return focus instanceof TextView ? "button " + ((TextView) focus).getText() : focus.toString();
    }

    public void press(int key) {
        down(key, 0);
        activity.getWindow().getDecorView().dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        settle();
    }

    public void down(int key, int repeat) {
        if (key == KeyEvent.KEYCODE_BACK) {
            ((androidx.activity.ComponentActivity) activity).getOnBackPressedDispatcher().onBackPressed();
            settle();
            return;
        }
        boolean handled = activity.getWindow().getDecorView().dispatchKeyEvent(new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, repeat));
        int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? View.FOCUS_LEFT : key == KeyEvent.KEYCODE_DPAD_RIGHT ? View.FOCUS_RIGHT
                : key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : key == KeyEvent.KEYCODE_DPAD_DOWN ? View.FOCUS_DOWN : 0;
        if (!handled && direction != 0 && focus() != null) {
            View next = focus().focusSearch(direction);
            if (next != null && next != focus()) {
                next.requestFocus(direction);
            }
        }
        settle();
    }

    public static Dialog dialog() {
        Dialog dialog = ShadowDialog.getLatestDialog();
        return dialog != null && dialog.isShowing() ? dialog : null;
    }

    public static ViewGroup choices() {
        assertNotNull("No list is open", dialog());
        return dialog().findViewById(R.id.op_sheet_items);
    }

    public static void choose(int index) {
        choices().getChildAt(index).performClick();
        settle();
    }

    public static void type(String text) {
        assertNotNull("Nothing asks for text", dialog());
        ((TextView) dialog().findViewById(R.id.op_input_text)).setText(text);
        dialog().findViewById(R.id.op_input_ok).performClick();
        settle();
    }
}
