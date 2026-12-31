package com.limelight.binding.input;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyByte;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import android.app.Activity;
import android.content.ComponentName;
import android.os.Binder;
import android.view.InputDevice;
import android.view.KeyEvent;

import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.binding.input.driver.AbstractController;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.input.ControllerPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.preferences.PreferenceConfiguration;
import com.limelight.ui.GameGestures;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.InOrder;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** What the controllers do when the menu over the game opens. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class ReleaseInputsTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private final NvConnection conn = mock(NvConnection.class);
    private PreferenceConfiguration prefs;
    private ControllerHandler handler;
    private Activity activity;
    private GameInputDevice opener;
    private int opened;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        activity = Robolectric.setupActivity(Activity.class);
        // The service of Shield devices, which ControllerHandler looks for: one that answers nothing
        Shadows.shadowOf(activity.getApplication()).setComponentNameAndServiceForBindService(new ComponentName("shield", "shield"), new Binder());
        prefs = PreferenceConfiguration.readPreferences(activity);
        prefs.enableBackMenu = true;
        prefs.mouseEmulation = true;
        handler = new ControllerHandler(activity, conn, new GameGestures() {
            @Override public void toggleKeyboard() {}
            @Override public void showGameMenu(GameInputDevice device) {
                opener = device;
                opened++;
                handler.onMenuOpened();
            }
        }, prefs);
    }

    @After
    public void tearDown() {
        handler.destroy();
    }

    private static class Pad extends AbstractController {
        Pad(int id) { super(id, null, 1, 2); }
        @Override public boolean start() { return true; }
        @Override public void stop() {}
        @Override public void rumble(short low, short high) {}
        @Override public void rumbleTriggers(short left, short right) {}
    }

    private void plug(int id) {
        handler.deviceAdded(new Pad(id));
    }

    private void report(int id, int buttons, float stick, float trigger) {
        handler.reportControllerState(id, buttons, stick, 0, 0, 0, trigger, 0);
    }

    private void verifyNeutral(int number) {
        verify(conn).sendControllerInput(eq((short) number), anyShort(), eq(0), eq((byte) 0), eq((byte) 0),
                eq((short) 0), eq((short) 0), eq((short) 0), eq((short) 0));
    }

    private void verifyNothingSent() {
        verify(conn, never()).sendControllerInput(anyShort(), anyShort(), anyInt(), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
    }

    /** Unknown devices, with ID 0, count as controllers. */
    private void key(int action, int code, long time) {
        KeyEvent event = new KeyEvent(time, time, action, code, 0, 0, 0, 0, 0, InputDevice.SOURCE_GAMEPAD);
        if (action == KeyEvent.ACTION_DOWN) handler.handleButtonDown(event); else handler.handleButtonUp(event);
    }

    private void startGesture() {
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 5000);
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 5050);
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 5150);
        clearInvocations(conn);
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 6000);
    }

    @Test
    public void everyConnectedControllerGetsTheRelease() {
        plug(1001);
        plug(1002);
        report(1001, ControllerPacket.A_FLAG, 1, 1);
        report(1002, ControllerPacket.PLAY_FLAG, 0, 0);
        clearInvocations(conn);
        handler.onMenuOpened();
        verifyNeutral(0);
        verifyNeutral(1);
    }

    @Test
    public void aControllerNeverUsed_isNotAnnounced() {
        plug(1001);
        handler.onMenuOpened();
        verifyNothingSent();
        verify(conn, never()).sendControllerArrivalEvent(anyByte(), anyShort(), anyByte(), anyInt(), anyShort());
    }

    @Test
    public void startGesture_opensTheMenu_andThePcSeesStartReleased() {
        startGesture();
        assertEquals(1, opened);
        assertNotNull(opener);
        verifyNeutral(0);
    }

    @Test
    public void startHeldAlone_stillSwitchesToMouse() {
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_START, 5000);
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_START, 6000);
        assertEquals(0, opened);
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 7000);
        verify(conn).sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
    }

    @Test
    public void menuOpen_controllersDoNotReachTheGame() {
        plug(1001);
        report(1001, 0, 0, 0);
        handler.onMenuOpened();
        clearInvocations(conn);
        report(1001, ControllerPacket.A_FLAG, 1, 0);
        handler.reportOscState(ControllerPacket.B_FLAG, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 0, (byte) 0);
        handler.reportControllerMotion(1001, MoonBridge.LI_MOTION_TYPE_GYRO, 1, 1, 1);
        verifyNothingSent();
        verify(conn, never()).sendControllerMotionEvent(anyByte(), anyByte(), anyFloat(), anyFloat(), anyFloat());

        handler.onMenuClosed();
        handler.reportOscState(0, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 0, (byte) 0);
        report(1001, ControllerPacket.X_FLAG, 0, 0);
        verify(conn).sendControllerInput(eq((short) 0), anyShort(), eq(ControllerPacket.X_FLAG), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
    }

    @Test
    public void mouseWithController_theClickIsReleased_andThePointerStops() {
        startGesture();
        assertFalse(opener.isMouseOn());
        handler.onMenuClosed();
        opener.toggleMouse();
        assertTrue(opener.isMouseOn());
        handler.reportOscState(ControllerPacket.A_FLAG, (short) 0, (short) 0, (short) 0, (short) 0, (byte) 0, (byte) 0);
        clearInvocations(conn);

        handler.reportOscState(ControllerPacket.A_FLAG, (short) 30000, (short) 0, (short) 0, (short) 0, (byte) 0, (byte) 0);
        ShadowLooper.idleMainLooper(60, TimeUnit.MILLISECONDS);
        verify(conn, times(1)).sendMouseMove(anyShort(), anyShort());
        clearInvocations(conn);

        handler.onMenuOpened();
        verify(conn).sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
        verify(conn, never()).sendMouseMove(anyShort(), anyShort());
        assertTrue("the mode itself stays", opener.isMouseOn());
    }

    @Test
    public void quitCombo_heldWhenTheMenuOpens_doesNotEndTheStreamLater() {
        for (int code : new int[]{KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_START}) {
            key(KeyEvent.ACTION_DOWN, code, 5000);
        }
        handler.onMenuOpened();
        handler.onMenuClosed();
        key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BUTTON_A, 9000);
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BUTTON_A, 9100);
        assertFalse(activity.isFinishing());
    }

    @Test
    public void gyro_isStopped() {
        InOrder order = inOrder(conn);
        plug(1001);
        report(1001, 0, 0, 0);
        handler.reportControllerMotion(1001, MoonBridge.LI_MOTION_TYPE_GYRO, 5, 5, 5);
        handler.onMenuOpened();
        order.verify(conn).sendControllerMotionEvent((byte) 0, MoonBridge.LI_MOTION_TYPE_GYRO, 5, 5, 5);
        order.verify(conn).sendControllerMotionEvent((byte) 0, MoonBridge.LI_MOTION_TYPE_GYRO, 0, 0, 0);
    }

    /** Runs something in the middle of the release, when the first neutral state is sent. */
    private void duringTheRelease(Runnable action) {
        boolean[] done = {false};
        doAnswer(call -> {
            if (!done[0]) {
                done[0] = true;
                action.run();
            }
            return null;
        }).when(conn).sendControllerInput(anyShort(), anyShort(), eq(0), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
    }

    private void verifyNoPressSent() {
        verify(conn, never()).sendControllerInput(anyShort(), anyShort(), eq(ControllerPacket.A_FLAG), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
    }

    @Test
    public void opening_blocksBeforeItReleases() {
        plug(1001);
        report(1001, ControllerPacket.X_FLAG, 0, 0);
        // On the same thread, so no lock can stop it: only the block can
        duringTheRelease(() -> report(1001, ControllerPacket.A_FLAG, 0, 0));
        handler.onMenuOpened();
        verifyNeutral(0);
        verifyNoPressSent();
    }

    @Test
    public void aReportFromTheUsbThread_whileOpening_isNotLeftHeld() throws Exception {
        plug(1001);
        report(1001, ControllerPacket.X_FLAG, 0, 0);
        Thread usb = new Thread(() -> {
            report(1001, ControllerPacket.A_FLAG, 1, 0);
            handler.reportControllerMotion(1001, MoonBridge.LI_MOTION_TYPE_GYRO, 5, 5, 5);
        });
        duringTheRelease(() -> {
            usb.start();
            joinFor(usb, 200);
        });
        handler.onMenuOpened();
        joinFor(usb, 60_000);
        assertFalse(usb.isAlive());
        verifyNeutral(0);
        verifyNoPressSent();
        verify(conn, never()).sendControllerMotionEvent(anyByte(), anyByte(), eq(5f), anyFloat(), anyFloat());
    }

    @Test
    public void aReportHalfWayThroughWhenTheMenuOpens_isSentBeforeTheRelease() throws Exception {
        plug(1001);
        report(1001, 0, 0, 0);
        clearInvocations(conn);
        Thread menu = new Thread(() -> handler.onMenuOpened());
        doAnswer(call -> {
            // The report has passed the check, and is being sent
            menu.start();
            joinFor(menu, 200);
            sent.add("press");
            return null;
        }).when(conn).sendControllerInput(anyShort(), anyShort(), eq(ControllerPacket.A_FLAG), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
        doAnswer(call -> sent.add("neutral")).when(conn).sendControllerInput(anyShort(), anyShort(), eq(0), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
        report(1001, ControllerPacket.A_FLAG, 0, 0);
        joinFor(menu, 60_000);
        assertEquals(Arrays.asList("press", "neutral"), sent);
    }

    @Test
    public void controllersPluggedOrUnplugged_waitForTheRelease() throws Exception {
        plug(1001);
        plug(1002);
        report(1001, ControllerPacket.X_FLAG, 0, 0);
        report(1002, ControllerPacket.X_FLAG, 0, 0);
        Pad second = new Pad(1002);
        Thread usb = new Thread(() -> {
            handler.deviceRemoved(second);
            plug(1003);
        });
        boolean[] waited = {false};
        duringTheRelease(() -> {
            usb.start();
            joinFor(usb, 200);
            waited[0] = usb.isAlive();
        });
        handler.onMenuOpened();
        joinFor(usb, 60_000);
        assertTrue(waited[0]);
        handler.onMenuClosed();
        report(1003, ControllerPacket.B_FLAG, 0, 0);
        verify(conn).sendControllerInput(eq((short) 1), anyShort(), eq(ControllerPacket.B_FLAG), anyByte(), anyByte(), anyShort(), anyShort(), anyShort(), anyShort());
    }

    @Test
    public void mouseModeMessage_isTranslated() {
        startGesture();
        opener.toggleMouse();
        assertEquals("Mouse with controller: on", ShadowToast.getTextOfLatestToast());
        opener.toggleMouse();
        assertEquals("Mouse with controller: off", ShadowToast.getTextOfLatestToast());
    }

    @Test
    @Config(qualifiers = "it")
    public void mouseModeMessage_inItalian() {
        startGesture();
        opener.toggleMouse();
        assertEquals("Mouse col controller: attivo", ShadowToast.getTextOfLatestToast());
    }

    private final List<String> sent = Collections.synchronizedList(new ArrayList<>());

    private static void joinFor(Thread thread, long ms) {
        try {
            thread.join(ms);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
    }
}
