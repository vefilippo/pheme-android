package com.limelight.nvstream;

import static org.junit.Assert.assertEquals;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;
import com.limelight.nvstream.jni.MoonBridge;
import com.limelight.shadows.ShadowMoonBridge;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = {NvConnectionHeldInputsTest.Bridge.class})
public class NvConnectionHeldInputsTest {
    public static final List<String> sent = Collections.synchronizedList(new ArrayList<>());
    /** Runs once, just before the next key or button goes out. */
    private static Runnable beforeSending;

    private static void before() {
        Runnable action = beforeSending;
        beforeSending = null;
        if (action != null) action.run();
    }

    @Implements(value = MoonBridge.class, isInAndroidSdk = false)
    public static class Bridge extends ShadowMoonBridge {
        @Implementation
        protected static void sendKeyboardInput(short key, byte direction, byte modifier, byte flags) {
            before();
            sent.add((direction == KeyboardPacket.KEY_DOWN ? "down " : "up ") + key + " " + flags);
        }

        @Implementation
        protected static void sendMouseButton(byte event, byte button) {
            before();
            sent.add((event == MouseButtonPacket.PRESS_EVENT ? "press " : "release ") + button);
        }
    }

    private NvConnection conn;

    @Before
    public void setUp() {
        conn = new NvConnection(ApplicationProvider.getApplicationContext(), new ComputerDetails.AddressTuple("127.0.0.1", 47989), 0,
                "id", new StreamConfiguration.Builder().build(), null, null);
        sent.clear();
        beforeSending = null;
    }

    private void key(int key, byte direction, int flags) {
        conn.sendKeyboardInput((short) key, direction, (byte) 0, (byte) flags);
    }

    @Test
    public void whatIsHeld_isReleased_lastFirst() {
        key(0xA0, KeyboardPacket.KEY_DOWN, 0);
        key(0x41, KeyboardPacket.KEY_DOWN, 1);
        key(0x42, KeyboardPacket.KEY_DOWN, 0);
        key(0x42, KeyboardPacket.KEY_UP, 0);
        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_RIGHT);
        conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT);
        conn.sendMouseButtonUp(MouseButtonPacket.BUTTON_LEFT);
        sent.clear();
        conn.releaseHeldInputs();
        assertEquals(Arrays.asList("up 65 1", "up 160 0", "release " + MouseButtonPacket.BUTTON_RIGHT), sent);
    }

    @Test
    public void onlyOnce_andNothingWhenNothingIsHeld() {
        conn.releaseHeldInputs();
        assertEquals(Collections.emptyList(), sent);
        key(0x41, KeyboardPacket.KEY_DOWN, 0);
        conn.releaseHeldInputs();
        sent.clear();
        conn.releaseHeldInputs();
        assertEquals(Collections.emptyList(), sent);
    }

    /** The release must not overtake a press that is on its way, or the PC keeps it down. */
    private void releaseWhileSending(Runnable press) throws Exception {
        Thread menu = new Thread(conn::releaseHeldInputs);
        beforeSending = () -> {
            menu.start();
            try {
                menu.join(200);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        };
        press.run();
        menu.join(60_000);
    }

    @Test
    public void aPressOnItsWay_isReleasedAfterIt() throws Exception {
        releaseWhileSending(() -> key(0x41, KeyboardPacket.KEY_DOWN, 0));
        assertEquals(Arrays.asList("down 65 0", "up 65 0"), sent);
        sent.clear();
        releaseWhileSending(() -> conn.sendMouseButtonDown(MouseButtonPacket.BUTTON_LEFT));
        assertEquals(Arrays.asList("press " + MouseButtonPacket.BUTTON_LEFT, "release " + MouseButtonPacket.BUTTON_LEFT), sent);
    }
}
