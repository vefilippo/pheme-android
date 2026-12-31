package com.limelight.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageManager;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Every condition under which 1.2.1 leaves a setting out, one at a time. */
public class SettingsConditionsTest {
    private final Set<String> features = new HashSet<>(Arrays.asList(PackageManager.FEATURE_TOUCHSCREEN,
            PackageManager.FEATURE_SENSOR_ACCELEROMETER, PackageManager.FEATURE_SENSOR_GYROSCOPE,
            PackageManager.FEATURE_USB_HOST, "android.software.picture_in_picture"));
    private int sdk = 33;
    private boolean vibrates = true, amplitude = true, hdr10 = true;

    private void assertHidden(String... keys) {
        assertEquals(new HashSet<>(Arrays.asList(keys)), SettingsConditions.hidden(sdk, features::contains, vibrates, amplitude, hdr10));
    }

    @Test
    public void aDeviceWithEverything_hidesNothing() {
        assertHidden();
    }

    @Test
    public void noTouchscreen_hidesTheGamepadAndTheVirtualKeys_butNotTheFullKeyboardAndTheTrackpad() {
        features.remove(PackageManager.FEATURE_TOUCHSCREEN);
        Set<String> hidden = SettingsConditions.hidden(sdk, features::contains, vibrates, amplitude, hdr10);
        assertEquals(18, hidden.size());
        Set<String> left = new HashSet<>(SettingsGroups.ON_SCREEN.keys);
        assertTrue(left.containsAll(hidden));
        left.removeAll(hidden);
        assertEquals(new HashSet<>(Arrays.asList("checkbox_enable_touch_sensitivity", "checkbox_enable_global_touch_sensitivity",
                "checkbox_enable_touch_sensitivity_rotation_auto", "seekbar_touch_sensitivity_opacity_x",
                "seekbar_touch_sensitivity_opacity_y", "seekbar_touchpad_sensitivity_opacity", "seekbar_touchpad_sensitivity_y_opacity",
                "seekbar_keyboard_axi_opacity", "onscreen_keyboard_autofit", "seekbar_onscreen_keyboard_height",
                "seekbar_onscreen_keyboard_width", "list_onscreen_keyboard_align_mode",
                "checkbox_enable_sticky_modifier_key_virtual_keyboard")), left);
    }

    @Test
    public void shield_hidesTheRemoteDesktopMouse() {
        features.add("com.nvidia.feature.shield");
        assertHidden("checkbox_absolute_mouse_mode");
    }

    @Test
    public void android11_hidesMotionSensors() {
        sdk = 30;
        assertHidden("checkbox_gamepad_motion_sensors");
    }

    @Test
    public void beforeOreo_hidesPipMouseModeAndStrength() {
        sdk = 25;
        assertHidden("checkbox_gamepad_motion_sensors", "checkbox_absolute_mouse_mode", "checkbox_enable_pip",
                "seekbar_vibrate_fallback_strength");
    }

    @Test
    public void beforeNougat_hidesHdr() {
        sdk = 23;
        assertTrue(SettingsConditions.hidden(sdk, features::contains, true, true, true).contains("checkbox_enable_hdr"));
    }

    @Test
    public void beforeMarshmallow_hidesTheChoiceOfMicrophone() {
        assertTrue(SettingsConditions.hidden(22, features::contains, true, true, true).contains("list_microphone_device"));
        assertTrue(!SettingsConditions.hidden(23, features::contains, true, true, true).contains("list_microphone_device"));
    }

    @Test
    public void motionFallback_needsOneOfTheSensors() {
        features.remove(PackageManager.FEATURE_SENSOR_GYROSCOPE);
        assertHidden();
        features.remove(PackageManager.FEATURE_SENSOR_ACCELEROMETER);
        assertHidden("checkbox_force_device_motion", "checkbox_gamepad_motion_fallback");
        features.add(PackageManager.FEATURE_SENSOR_GYROSCOPE);
        assertHidden();
    }

    @Test
    public void noUsbHost_hidesTheUsbDriver() {
        features.remove(PackageManager.FEATURE_USB_HOST);
        assertHidden("checkbox_usb_bind_all", "checkbox_usb_driver");
    }

    @Test
    public void pip_needsTheFeature_andIsHiddenOnFireOs() {
        features.add("com.amazon.software.fireos");
        assertHidden("checkbox_enable_pip");
        features.removeAll(Arrays.asList("com.amazon.software.fireos", "android.software.picture_in_picture"));
        assertHidden("checkbox_enable_pip");
    }

    @Test
    public void noVibration_hidesAllOfIt() {
        vibrates = false;
        assertHidden("checkbox_vibrate_fallback", "seekbar_vibrate_fallback_strength", "checkbox_vibrate_osc",
                "checkbox_vibrate_keyboard", "checkbox_enable_device_rumble");
    }

    @Test
    public void noStrengthControl_hidesOnlyTheStrength() {
        amplitude = false;
        assertHidden("seekbar_vibrate_fallback_strength");
    }

    @Test
    public void screenWithoutHdr10_hidesHdr() {
        hdr10 = false;
        assertHidden("checkbox_enable_hdr");
    }

    @Test
    public void whatIsHidden_existsAsASetting() {
        Set<String> all = new HashSet<>();
        for (SettingsGroups group : SettingsGroups.values()) {
            all.addAll(group.keys);
        }
        Set<String> hidden = SettingsConditions.hidden(21, f -> false, false, false, false);
        hidden.removeAll(all);
        assertEquals(Collections.emptySet(), hidden);
    }
}
