package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class VoiceTypingStateTest {
    private SharedPreferences prefs;
    private VoiceTypingState state;

    @Before public void setUp() {
        prefs = ((android.content.Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_voice_typing", 0);
        prefs.edit().clear().commit();
        state = new VoiceTypingState(prefs);
    }

    @Test public void disabledByDefaultAndEnabledPersists() {
        assertFalse(state.isEnabled());
        state.setEnabled(true);
        assertTrue(state.isEnabled());
        assertTrue(new VoiceTypingState(prefs).isEnabled());
        state.setEnabled(false);
        assertFalse(new VoiceTypingState(prefs).isEnabled());
    }
    @Test public void listenersAreNotifiedOfChangesOnly() {
        List<Boolean> seen = new ArrayList<>();
        VoiceTypingState.Listener l = seen::add;
        state.addListener(l);
        state.setEnabled(true);
        state.setEnabled(true);
        state.setEnabled(false);
        assertEquals(Arrays.asList(true, false), seen);
        state.removeListener(l);
        state.setEnabled(true);
        assertEquals(2, seen.size());
    }
    @Test public void throwingListenerDoesNotEscapeOrStopOthers() {
        List<Boolean> seen = new ArrayList<>();
        state.addListener(on -> { throw new IllegalStateException("boom"); });
        state.addListener(seen::add);
        state.setEnabled(true);
        assertTrue(state.isEnabled());
        assertEquals(Arrays.asList(true), seen);
    }
    @Test public void statusDefaultsToOff() {
        assertEquals(VoiceTypingState.Status.OFF, state.status());
        assertEquals("", state.detail());
    }
    @Test public void enabledWithoutStreamIsWaiting() {
        state.setEnabled(true);
        assertEquals(VoiceTypingState.Status.WAITING_FOR_STREAM, state.status());
    }
    @Test public void reportedStatusShowsOnlyWhileEnabled() {
        state.setStatus(VoiceTypingState.Status.SERVER_PROBLEM, "10.0.0.2:8000");
        assertEquals(VoiceTypingState.Status.OFF, state.status());
        assertEquals("", state.detail());
        state.setEnabled(true);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
        assertEquals("10.0.0.2:8000", state.detail());
        state.setStatus(VoiceTypingState.Status.LISTENING, null);
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
        assertEquals("", state.detail());
    }
}
