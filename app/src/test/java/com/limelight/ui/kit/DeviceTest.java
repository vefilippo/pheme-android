package com.limelight.ui.kit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.UiModeManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;
import com.limelight.utils.UiHelper;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class DeviceTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    private void has(String feature, boolean present) {
        shadowOf(context.getPackageManager()).setSystemFeature(feature, present);
    }

    @Test
    public void phone() {
        has(PackageManager.FEATURE_TOUCHSCREEN, true);
        assertFalse(Device.isTv(context));
        assertTrue(Device.hasTouch(context));
    }

    @Test
    public void tv_byItsFeatures() {
        has(PackageManager.FEATURE_TOUCHSCREEN, false);
        has(PackageManager.FEATURE_LEANBACK, true);
        assertTrue(Device.isTv(context));
        assertFalse(Device.hasTouch(context));
    }

    @Test
    public void tv_byItsMode() {
        UiModeManager uiMode = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        shadowOf(uiMode).currentModeType = Configuration.UI_MODE_TYPE_TELEVISION;
        assertTrue(Device.isTv(context));
    }

    /**
     * What an activity gets in attachBaseContext(). Its services belong to the activity, which isn't ready yet:
     * on Android 17 the one for the TV mode then fails with a NullPointerException.
     */
    private Context beforeTheActivityIsReady() {
        return new ContextWrapper(context) {
            @Override
            public Object getSystemService(String name) {
                throw new NullPointerException("The activity has no context yet");
            }
        };
    }

    @Test
    public void tv_isKnownBeforeTheActivityIsReady() {
        UiModeManager uiMode = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        shadowOf(uiMode).currentModeType = Configuration.UI_MODE_TYPE_TELEVISION;
        assertTrue(Device.isTv(beforeTheActivityIsReady()));
        Configuration override = new Configuration();
        Device.addTvLook(beforeTheActivityIsReady(), override);
        assertTrue(override.uiMode == Configuration.UI_MODE_TYPE_TELEVISION);
    }

    @Test
    public void language_isKnownBeforeTheActivityIsReady() {
        assertFalse(UiHelper.languageOverride(beforeTheActivityIsReady()).getLocales().isEmpty());
    }
}
