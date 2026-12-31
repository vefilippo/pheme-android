package com.limelight.ui.kit;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.view.ContextThemeWrapper;

import com.limelight.R;

public final class Device {
    private Device() {}

    public static boolean isTv(Context context) {
        UiModeManager uiMode = (UiModeManager) forServices(context).getSystemService(Context.UI_MODE_SERVICE);
        if (uiMode != null && uiMode.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION) {
            return true;
        }
        PackageManager packages = context.getPackageManager();
        return packages.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || packages.hasSystemFeature(PackageManager.FEATURE_TELEVISION);
    }

    /**
     * The app's context, for services that say something about the device. In attachBaseContext() an activity's own
     * ones already belong to the activity, which can't answer yet: Android 17 fails there.
     */
    public static Context forServices(Context context) {
        Context app = context.getApplicationContext();
        return app == null ? context : app;
    }

    /**
     * Boxes with a TV's features that say they aren't in TV mode would get a phone's margins and sizes: Android picks
     * those by the mode. This puts the mode into what a context is going to override.
     */
    public static void addTvLook(Context context, Configuration override) {
        if (lacksTvLook(context)) {
            override.uiMode = Configuration.UI_MODE_TYPE_TELEVISION;
        }
    }

    /** The context itself, except on such a box. For a window over an activity that doesn't use {@link #addTvLook}. */
    public static Context withTvLook(Context context) {
        if (!lacksTvLook(context)) {
            return context;
        }
        // The new resources come from the device, so what the activity has made its own is said again
        Configuration override = new Configuration();
        override.fontScale = 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            override.setLocales(context.getResources().getConfiguration().getLocales());
        } else {
            override.setLocale(context.getResources().getConfiguration().locale);
        }
        addTvLook(context, override);
        ContextThemeWrapper tv = new ContextThemeWrapper(context, R.style.Theme_Opossum);
        tv.applyOverrideConfiguration(override);
        return tv;
    }

    private static boolean lacksTvLook(Context context) {
        int mode = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK;
        return mode != Configuration.UI_MODE_TYPE_TELEVISION && isTv(context);
    }

    public static boolean hasTouch(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN);
    }
}
