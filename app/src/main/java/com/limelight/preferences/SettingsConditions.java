package com.limelight.preferences;

import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Which settings a device has no use for. */
final class SettingsConditions {
    interface Features {
        boolean has(String feature);
    }

    /** The on-screen gamepad and the virtual keys. The full keyboard and the trackpad stay without a touchscreen too. */
    private static final String[] TOUCH_ONLY = {
            "checkbox_show_onscreen_controls", "checkbox_hide_osc_when_has_gamepad", "checkbox_onscreen_style_official",
            "checkbox_vibrate_osc", "checkbox_only_show_L3R3", "checkbox_show_guide_button", "seekbar_osc_opacity",
            "checkbox_enable_analog_stick_new", "seekbar_osc_free_analog_stick_opacity", "option_reset_osc_preference",
            "checkbox_enable_keyboard", "checkbox_enable_clear_default_special_button", "checkbox_vibrate_keyboard",
            "keyboard_axi_list", "checkbox_enable_keyboard_square", "option_reset_osc", "import_keyboard_file",
            "export_keyboard_file"};

    private SettingsConditions() {}

    /**
     * @param sdk       the device's API level
     * @param vibrates  it can vibrate by itself
     * @param amplitude and with a strength
     * @param hdr10     its screen shows HDR10
     * @return the keys to leave out
     */
    static Set<String> hidden(int sdk, Features features, boolean vibrates, boolean amplitude, boolean hdr10) {
        Set<String> hidden = new HashSet<>();
        if (!features.has(PackageManager.FEATURE_TOUCHSCREEN)) {
            hidden.addAll(Arrays.asList(TOUCH_ONLY));
        }
        // Remote desktop mouse mode needs pointer capture, which came with Oreo. NVIDIA SHIELD devices support raw mouse
        // input in pointer capture mode instead.
        if (sdk < Build.VERSION_CODES.O || features.has("com.nvidia.feature.shield")) {
            hidden.add("checkbox_absolute_mouse_mode");
        }
        // Support for motion, LED, battery, and other extensions were introduced in S
        if (sdk < Build.VERSION_CODES.S) {
            hidden.add("checkbox_gamepad_motion_sensors");
        }
        if (!features.has(PackageManager.FEATURE_SENSOR_ACCELEROMETER) && !features.has(PackageManager.FEATURE_SENSOR_GYROSCOPE)) {
            hidden.add("checkbox_force_device_motion");
            hidden.add("checkbox_gamepad_motion_fallback");
        }
        if (!features.has(PackageManager.FEATURE_USB_HOST)) {
            hidden.add("checkbox_usb_bind_all");
            hidden.add("checkbox_usb_driver");
        }
        // PiP came with Oreo, some low RAM devices don't have it, and on Fire OS it violates the Amazon App Store
        // guidelines for some reason
        if (sdk < Build.VERSION_CODES.O || !features.has("android.software.picture_in_picture")
                || features.has("com.amazon.software.fireos")) {
            hidden.add("checkbox_enable_pip");
        }
        if (!vibrates) {
            hidden.addAll(Arrays.asList("checkbox_vibrate_fallback", "seekbar_vibrate_fallback_strength",
                    "checkbox_vibrate_osc", "checkbox_vibrate_keyboard", "checkbox_enable_device_rumble"));
        } else if (sdk < Build.VERSION_CODES.O || !amplitude) {
            hidden.add("seekbar_vibrate_fallback_strength");
        }
        if (sdk < Build.VERSION_CODES.N || !hdr10) {
            hidden.add("checkbox_enable_hdr");
        }
        // The microphone can only be picked from M on
        if (sdk < Build.VERSION_CODES.M) {
            hidden.add(PreferenceConfiguration.MICROPHONE_DEVICE_PREF_STRING);
        }
        return hidden;
    }
}
