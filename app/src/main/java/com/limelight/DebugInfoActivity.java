package com.limelight;

import android.content.Context;
import android.hardware.Sensor;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.limelight.ui.kit.ActionItem;
import com.limelight.ui.kit.ActionSheet;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.DeviceUtils;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** For whoever looks for a problem: what this device is, its gamepads, and whether they vibrate. */
public class DebugInfoActivity extends AppCompatActivity {
    private TextView gamepadInfo, strength;
    private Vibrator vibrator;
    private final List<InputDevice> gamepads = new ArrayList<>();
    /** The gamepad that was made to vibrate last. */
    private Vibrator vibratorOnline;
    private int simulatedAmplitude = 220;

    /** The language belongs to the activity itself, so that no change of the device takes it away. */
    @Override
    protected void attachBaseContext(Context newBase) {
        applyOverrideConfiguration(UiHelper.languageOverride(newBase));
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.op_debug_info);
        UiHelper.notifyOpossumPage(this);

        gamepadInfo = findViewById(R.id.tx_game_pad_info);
        strength = findViewById(R.id.op_debug_strength);
        TextView device = findViewById(R.id.tx_content);

        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        device.setText(getString(R.string.debug_info_app_version) + " " + getString(R.string.app_label) + " "
                + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")"
                + "\n" + getString(R.string.debug_info_android_version) + " " + DeviceUtils.getSDKVersionName()
                + "\n" + getString(R.string.debug_info_api_version) + " " + Build.VERSION.SDK_INT
                + "\n" + getString(R.string.debug_info_kernel_version) + " " + System.getProperty("os.version")
                + "\n" + getString(R.string.debug_info_brand_model) + " " + DeviceUtils.getManufacturer() + " - " + DeviceUtils.getModel());

        TextView testDevice = button(R.id.bt_vibrator, () -> askVibration(vibrator, getString(R.string.screens_debug_title)));
        testDevice.setText(getString(R.string.debug_info_test_device_vibration,
                getString(vibrator.hasVibrator() ? R.string.debug_info_has_vibration_motor : R.string.debug_info_no_vibration_motor)));
        button(R.id.bt_vibrator_gamepad, this::askGamepad);
        button(R.id.bt_vibrator_cancle, this::cancelRumble);
        button(R.id.bt_update_gamepad, this::updateGamePad);

        SeekBar bar = findViewById(R.id.op_debug_strength_bar);
        FocusOutline.apply(bar, R.drawable.op_focus_control);
        bar.setProgress(simulatedAmplitude);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                simulatedAmplitude = progress;
                showStrength();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        showStrength();
        updateGamePad();
    }

    private TextView button(int id, Runnable action) {
        TextView button = findViewById(id);
        FocusOutline.apply(button, R.drawable.op_focus_pill);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private void showStrength() {
        strength.setText(getString(R.string.screens_debug_strength, simulatedAmplitude));
    }

    private void cancelRumble() {
        if (vibratorOnline != null) {
            vibratorOnline.cancel();
        }
        vibrator.cancel();
    }

    private void askVibration(Vibrator target, String title) {
        ActionSheet.show(this, title, getString(R.string.debug_info_please_choose), Arrays.asList(
                new ActionItem(0, getString(R.string.debug_info_simple_vibration), false, null),
                new ActionItem(1, getString(R.string.debug_info_continuous_hd_vibration), false, null)), id -> {
            if (id == 0) {
                target.vibrate(1000);
            } else {
                cancelRumble();
                if (target != vibrator) {
                    vibratorOnline = target;
                }
                rumble(target);
            }
        }, null);
    }

    private void askGamepad() {
        if (gamepads.isEmpty()) {
            ShortMessage.show(this, R.string.debug_info_no_gamepad_detected, true);
            return;
        }
        List<InputDevice> shown = new ArrayList<>(gamepads);
        List<ActionItem> items = new ArrayList<>();
        for (int i = 0; i < shown.size(); i++) {
            items.add(new ActionItem(i, shown.get(i).getName(), false, null));
        }
        ActionSheet.show(this, getString(R.string.debug_info_test_gamepad_rumble), getString(R.string.debug_info_please_choose), items, id -> {
            InputDevice gamepad = shown.get(id);
            if (gamepad.getVibrator().hasVibrator()) {
                askVibration(gamepad.getVibrator(), gamepad.getName());
            } else {
                ShortMessage.show(this, R.string.debug_info_no_vibrator, false);
            }
        }, null);
    }

    private void rumble(Vibrator vibrator) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{1000}, new int[]{simulatedAmplitude}, 0));
        } else {
            long pwmPeriod = 20;
            long onTime = (long) ((simulatedAmplitude / 255.0) * pwmPeriod);
            long offTime = pwmPeriod - onTime;
            AudioAttributes audioAttributes = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .build();
            vibrator.vibrate(new long[]{0, onTime, offTime}, 0, audioAttributes);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelRumble();
    }

    private void updateGamePad() {
        gamepads.clear();
        StringBuffer sb = new StringBuffer();
        sb.append("\n");
        int[] deviceIds = InputDevice.getDeviceIds();
        for (int deviceId : deviceIds) {
            InputDevice dev = InputDevice.getDevice(deviceId);
            if (dev == null) {
                // Unplugged just now
                continue;
            }
            int sources = dev.getSources();
            if (((sources & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD)
                    || ((sources & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK)) {
                if (getMotionRangeForJoystickAxis(dev, MotionEvent.AXIS_X) != null &&
                        getMotionRangeForJoystickAxis(dev, MotionEvent.AXIS_Y) != null) {
                    // This is a gamepad
                    gamepads.add(dev);
                    sb.append(getString(R.string.debug_info_name) + dev.getName());
                    sb.append("\n");
                    sb.append(getString(R.string.debug_info_sensors));
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        String sensor = "";
                        if (dev.getSensorManager().getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null) {
                            sensor += getString(R.string.debug_info_accelerometer);
                        }
                        if (dev.getSensorManager().getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null) {
                            sensor += getString(R.string.debug_info_gyroscope);
                        }
                        if (sensor.length() == 0) {
                            sb.append(getString(R.string.debug_info_no_relevant_driver));
                        } else {
                            sb.append(sensor);
                        }
                        sb.append("\n");
                    } else {
                        sb.append(getString(R.string.debug_info_no_api_below_android12));
                        sb.append("\n");
                    }
                    sb.append(getString(R.string.debug_info_vid_pid) + dev.getVendorId() + "_" + dev.getProductId()
                            + "\t    [" + String.format("%04x", dev.getVendorId()) + "_" + String.format("%04x", dev.getProductId()) + "]");
                    sb.append("\n");
                    sb.append(getString(R.string.debug_info_vibration) + (dev.getVibrator().hasVibrator() ? getString(R.string.debug_info_supported) : getString(R.string.debug_info_not_supported)));
                    sb.append("\n");
                    sb.append(getString(R.string.debug_info_details) + "\n");
                    sb.append(dev.toString());
                    sb.append("\n");
                }
            }
        }
        gamepadInfo.setText(getString(R.string.debug_info_number_of_gamepads) + gamepads.size() + "\n" + sb);
    }

    private static InputDevice.MotionRange getMotionRangeForJoystickAxis(InputDevice dev, int axis) {
        InputDevice.MotionRange range;

        // First get the axis for SOURCE_JOYSTICK
        range = dev.getMotionRange(axis, InputDevice.SOURCE_JOYSTICK);
        if (range == null) {
            // Now try the axis for SOURCE_GAMEPAD
            range = dev.getMotionRange(axis, InputDevice.SOURCE_GAMEPAD);
        }

        return range;
    }
}
