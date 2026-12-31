package com.limelight.binding.input;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import android.app.Activity;
import android.content.ComponentName;
import android.os.Binder;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.SparseArray;
import android.view.InputDevice;

import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.nvstream.NvConnection;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.GameGestures;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** How strongly the phone or tablet vibrates in place of the controller. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class DeviceVibrationTest {
    /** 200 of 255 on the large motor alone, which counts for 80%. */
    private static final short MOTOR = (short) 0xC800;
    private static final int FULL = 160;

    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private final Vibrator device = mock(Vibrator.class);
    private final Vibrator controller = mock(Vibrator.class);
    private PreferenceConfiguration prefs;
    private ControllerHandler handler;
    private ControllerHandler.InputDeviceContext context;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        Activity activity = Robolectric.setupActivity(Activity.class);
        // The service of Shield devices, which ControllerHandler looks for: one that answers nothing
        Shadows.shadowOf(activity.getApplication()).setComponentNameAndServiceForBindService(new ComponentName("shield", "shield"), new Binder());
        prefs = PreferenceConfiguration.readPreferences(activity);
        prefs.vibrateFallbackToDevice = true;
        handler = new ControllerHandler(activity, mock(NvConnection.class), mock(GameGestures.class), prefs);
        when(device.hasAmplitudeControl()).thenReturn(true);
        when(controller.hasAmplitudeControl()).thenReturn(true);
        ReflectionHelpers.setField(handler, "deviceVibrator", device);
        context = handler.new InputDeviceContext();
        context.inputDevice = mock(InputDevice.class);
        ReflectionHelpers.<SparseArray<Object>>getField(handler, "inputDeviceContexts").put(7, context);
    }

    @After
    public void tearDown() {
        handler.destroy();
    }

    private void vibrates(Vibrator vibrator, int strength, int amplitude) {
        prefs.vibrateFallbackToDeviceStrength = strength;
        clearInvocations(vibrator);
        handler.handleRumble((short) 0, MOTOR, (short) 0);
        verify(vibrator).vibrate(eq(VibrationEffect.createOneShot(60000, amplitude)), any(VibrationAttributes.class));
    }

    @Test
    public void always_followsTheStrength() {
        prefs.enableDeviceRumble = true;
        context.vibrator = device;
        vibrates(device, 100, FULL);
        vibrates(device, 50, FULL / 2);
        vibrates(device, 200, 204);
    }

    @Test
    public void whenTheControllerCannot_followsTheStrength() {
        vibrates(device, 100, FULL);
        vibrates(device, 50, FULL / 2);
    }

    /** The setting is about this device only. */
    @Test
    public void theController_keepsItsOwnStrength() {
        context.vibrator = controller;
        vibrates(controller, 50, FULL);
    }

    @Test
    public void noStrength_isNoVibration() {
        prefs.enableDeviceRumble = true;
        prefs.vibrateFallbackToDeviceStrength = 0;
        context.vibrator = device;
        handler.handleRumble((short) 0, MOTOR, (short) 0);
        verify(device).cancel();
    }
}
