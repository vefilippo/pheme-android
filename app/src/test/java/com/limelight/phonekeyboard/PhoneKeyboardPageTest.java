package com.limelight.phonekeyboard;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.voicetyping.VoiceTypingState;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class PhoneKeyboardPageTest {
    private String readAsset(String path) throws Exception {
        Context c = ApplicationProvider.getApplicationContext();
        try (InputStream in = c.getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    @Test public void pageIsSelfContainedAndUsesTheApi() throws Exception {
        String html = readAsset("phone_keyboard/index.html");
        assertFalse("no external resources", html.matches("(?s).*(src|href)=\"https?://.*"));
        assertFalse("no url() or http refs", html.contains("http://") || html.contains("https://"));
        assertTrue(html.contains("/api/text")); assertTrue(html.contains("/api/key")); assertTrue(html.contains("/api/status"));
        assertTrue(html.contains("/api/combo")); assertTrue(html.contains("/api/mouse"));
        assertTrue(html.contains("X-Pheme-Key"));
        for (String k : new String[]{"enter","backspace","tab","esc","left","up","down","right"}) assertTrue(k, html.contains("'" + k + "'"));
        assertTrue(html.contains("allow keyboard input for this client"));
        assertTrue(html.contains("/api/voice"));
        assertTrue(html.contains("id=\"voice\""));
    }

    /** Every voice typing status the app reports has its own text on the page. */
    @Test public void pageHasTextForEveryVoiceStatus() throws Exception {
        String html = readAsset("phone_keyboard/index.html");
        for (VoiceTypingState.Status s : VoiceTypingState.Status.values()) {
            String key = s.name().toLowerCase(Locale.ROOT);
            assertTrue(key, html.contains("    " + key + ": "));
        }
        assertTrue(html.contains("mic_problem: 'Microphone unavailable'"));
    }

    /** The name of the old app is only left in what the app and a paired phone have agreed on. */
    @Test public void pageHasTheNewName() throws Exception {
        String html = readAsset("phone_keyboard/index.html");
        assertTrue(html.contains("<title>Opossum Play keyboard</title>"));
        String rest = html.replace("X-Pheme-Key", "").replaceAll("'pheme-(pw|tab|speed)'", "").replace("name=\"pheme-text\"", "");
        assertFalse(rest.toLowerCase(Locale.ROOT).contains("pheme"));
        // What a phone has saved must stay readable
        for (String key : new String[]{"pheme-pw", "pheme-tab", "pheme-speed"}) assertTrue(key, html.contains("getItem('" + key + "')"));
    }

    /** Every text that is marked for it has its Italian one, and none is left over. */
    @Test public void pageHasEveryTextInItalianToo() throws Exception {
        String html = readAsset("phone_keyboard/index.html");
        String italian = html.substring(html.indexOf("var IT = {"), html.indexOf("if (ITALIAN) {"));
        java.util.Set<String> used = new java.util.TreeSet<>(), there = new java.util.TreeSet<>();
        java.util.regex.Matcher marks = java.util.regex.Pattern.compile("data-[tlp]=\"(\\w+)\"").matcher(html);
        while (marks.find()) used.add(marks.group(1));
        used.add("title");
        java.util.regex.Matcher texts = java.util.regex.Pattern.compile("(\\w+): '").matcher(italian);
        while (texts.find()) there.add(texts.group(1));
        org.junit.Assert.assertEquals(used, there);
        // Twice each: once per language
        for (VoiceTypingState.Status s : VoiceTypingState.Status.values()) {
            org.junit.Assert.assertEquals(s.name(), 3, html.split("    " + s.name().toLowerCase(Locale.ROOT) + ": ", -1).length);
        }
    }
}
