package com.limelight.preferences;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.view.Display;
import android.view.WindowInsets;

import androidx.annotation.IdRes;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.limelight.ui.kit.Device;
import com.limelight.utils.ServerHelper;
import com.limelight.utils.UiHelper;

/** What the settings and the profile editor share: a page with a {@link SettingsFragment}, which Android can make again. */
public abstract class SettingsScreen extends AppCompatActivity {
    private int displayPixels;
    private float fontScale;
    @IdRes
    private int fragmentContainer;

    /** The language belongs to the activity itself, so that no change of the device takes it away. */
    @Override
    protected void attachBaseContext(Context newBase) {
        applyOverrideConfiguration(UiHelper.languageOverride(newBase));
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        displayPixels = countDisplayPixels();
        fontScale = getResources().getConfiguration().fontScale;
    }

    /** @param again Android made the screen again, and the fragment with it */
    protected void setPage(@LayoutRes int layout, @IdRes int container, Class<? extends SettingsFragment> fragment, boolean again) {
        fragmentContainer = container;
        setContentView(layout);
        UiHelper.notifyNewRootView(this);
        if (Device.isTv(this)) {
            // The page has the whole of a TV's margins by itself
            findViewById(android.R.id.content).setPadding(0, 0, 0, 0);
        }
        if (!again) {
            getSupportFragmentManager().beginTransaction().replace(container, fragment, null).commitNow();
        }
    }

    @Nullable
    protected SettingsFragment getSettings() {
        return fragmentContainer == 0 ? null : (SettingsFragment) getSupportFragmentManager().findFragmentById(fragmentContainer);
    }

    /** Another language was picked in this screen. */
    protected void onLanguagePicked() {}

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();

        // We have to use this hack on Android 9 because we don't have Display.getCutout()
        // which was added in Android 10.
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.P) {
            // Insets can be null when the activity is recreated on screen rotation
            // https://stackoverflow.com/questions/61241255/windowinsets-getdisplaycutout-is-null-everywhere-except-within-onattachedtowindo
            WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
            SettingsFragment settings = getSettings();
            if (insets != null && settings != null) {
                SettingsFragment.displayCutoutP = insets.getDisplayCutout();
                settings.fillPictureLists();
            }
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Text of another size has to be made again. If the display's physical pixel count has changed, we consider that
        // it's a new display, and the settings include display-dependent values.
        //
        // NB: We aren't using displayId here because that stays the same (DEFAULT_DISPLAY) when
        // switching between screens on a foldable device.
        if (newConfig.fontScale != fontScale || countDisplayPixels() != displayPixels) {
            recreate();
        }
    }

    private int countDisplayPixels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return 0;
        }
        Display.Mode mode = ServerHelper.getActiveDisplay(this, PreferenceConfiguration.readPreferences(this)).getMode();
        return mode.getPhysicalWidth() * mode.getPhysicalHeight();
    }
}
