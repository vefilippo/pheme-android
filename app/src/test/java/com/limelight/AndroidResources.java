package com.limelight;

import android.app.Activity;
import android.content.res.Configuration;
import android.view.ContextThemeWrapper;

import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

/** What Android does to the resources it has given out. Its own classes do it, so an activity's override counts. */
public final class AndroidResources {
    private AndroidResources() {}

    public static Object manager() throws Exception {
        return ReflectionHelpers.callStaticMethod(Class.forName("android.app.ResourcesManager"), "getInstance");
    }

    /** What the activity has asked to have its own way, or null. */
    public static Configuration ownOverride(Activity activity) {
        return ReflectionHelpers.callInstanceMethod(ContextThemeWrapper.class, activity, "getOverrideConfiguration");
    }

    /** ActivityThread's way with a new configuration of the device. @param told an activity that hears of it, or null */
    public static void deviceIsNow(Configuration device, Activity told) throws Exception {
        Object manager = manager();
        int seq = ReflectionHelpers.getField(ReflectionHelpers.callInstanceMethod(manager, "getConfiguration"), "seq");
        ReflectionHelpers.setField(device, "seq", seq + 1);
        ReflectionHelpers.callInstanceMethod(manager, "applyConfigurationToResources",
                ClassParameter.from(Configuration.class, device),
                ClassParameter.from(Class.forName("android.content.res.CompatibilityInfo"), null));
        if (told != null) {
            Configuration merged = new Configuration(device);
            Configuration own = ownOverride(told);
            if (own != null) {
                merged.updateFrom(own);
            }
            told.onConfigurationChanged(merged);
        }
    }
}
