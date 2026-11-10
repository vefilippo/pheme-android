package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class VoiceTypingConfigTest {
    private SharedPreferences prefs;

    @Before public void setUp() {
        prefs = ((Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_voice_typing_config", 0);
        prefs.edit().clear().commit();
    }

    private VoiceTypingConfig withUrl(String url) {
        prefs.edit().putString(VoiceTypingConfig.KEY_SERVER_URL, url).commit();
        return VoiceTypingConfig.from(prefs);
    }

    @Test public void defaultsAreEmptyAndNotConfigured() {
        VoiceTypingConfig c = VoiceTypingConfig.from(prefs);
        assertEquals("", c.serverUrl);
        assertEquals("", c.token);
        assertFalse(c.enterFirst);
        assertFalse(c.isConfigured());
    }
    @Test public void emptyUrlIsNotConfigured() {
        assertFalse(withUrl("").isConfigured());
    }
    @Test public void urlWithoutSchemeIsNotConfigured() {
        VoiceTypingConfig c = withUrl("192.168.1.5:8767");
        assertEquals("192.168.1.5:8767", c.serverUrl);
        assertFalse(c.isConfigured());
    }
    @Test public void httpUrlIsConfiguredAndNormalized() {
        VoiceTypingConfig c = withUrl("http://192.168.1.5:8767/");
        assertEquals("http://192.168.1.5:8767", c.serverUrl);
        assertTrue(c.isConfigured());
    }
    @Test public void httpsUrlIsConfigured() {
        assertTrue(withUrl("https://whisper.lan").isConfigured());
    }
    @Test public void urlIsTrimmedBeforeTheSlashIsRemoved() {
        VoiceTypingConfig c = withUrl("  http://192.168.1.5:8767/ \n");
        assertEquals("http://192.168.1.5:8767", c.serverUrl);
        assertTrue(c.isConfigured());
    }
    @Test public void tokenAndEnterFirstAreRead() {
        prefs.edit().putString(VoiceTypingConfig.KEY_SERVER_TOKEN, " secret ")
                .putBoolean(VoiceTypingConfig.KEY_ENTER_FIRST, true).commit();
        VoiceTypingConfig c = VoiceTypingConfig.from(prefs);
        assertEquals("secret", c.token);
        assertTrue(c.enterFirst);
    }
    @Test public void hasOverrideOnlyWhenAnAddressIsSet() {
        assertFalse(VoiceTypingConfig.from(prefs).hasOverride());
        assertFalse(withUrl("").hasOverride());
        assertFalse(withUrl("   ").hasOverride());
        assertTrue(withUrl("http://192.168.1.5:8767").hasOverride());
        assertTrue(withUrl("192.168.1.5:8767").hasOverride()); // set but invalid: still an override
    }
}
