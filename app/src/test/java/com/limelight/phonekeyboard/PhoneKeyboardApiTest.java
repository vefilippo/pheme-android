package com.limelight.phonekeyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.voicetyping.VoiceTypingState;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class PhoneKeyboardApiTest {
    private long now = 0;
    private PairedPhoneStore store;
    private PairingCodes codes;
    private PhoneKeyboardHub hub;
    private RecordingSink sink;
    private PhoneKeyboardApi api;
    private PairedPhone phone;
    private VoiceTypingState voice;
    private final boolean[] paired = {false};

    @Before public void setUp() {
        SharedPreferences prefs = ((android.content.Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_api_phones", 0);
        prefs.edit().clear().commit();
        Clock clock = () -> now;
        store = new PairedPhoneStore(prefs, clock);
        codes = new PairingCodes(clock);
        hub = new PhoneKeyboardHub(Runnable::run);
        sink = new RecordingSink();
        SharedPreferences voicePrefs = ((android.content.Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_api_voice", 0);
        voicePrefs.edit().clear().commit();
        voice = new VoiceTypingState(voicePrefs);
        api = new PhoneKeyboardApi(store, codes, hub, "<html>page</html>", () -> paired[0] = true, voice,
                ((android.content.Context) ApplicationProvider.getApplicationContext())::getString);
        phone = store.addPhone("test");
    }

    private static Map<String, String> ua(String s) {
        return Collections.singletonMap("user-agent", s);
    }
    private static Map<String, String> noHeaders() { return new HashMap<>(); }
    private static Map<String, String> key(PairedPhone p) {
        return Collections.singletonMap("x-pheme-key", p.secret);
    }
    private static String json(String text) {
        try { return new JSONObject().put("text", text).toString(); } catch (Exception e) { throw new RuntimeException(e); }
    }

    @Test public void pairRedirectsToPhonePageOnce() {
        String code = codes.issue();
        ApiResponse r = api.handle("GET", "/pair/" + code, ua("Mozilla (iPhone; CPU)"), "");
        assertEquals(302, r.status);
        assertEquals("no-store", r.headers.get("Cache-Control"));
        String secret = r.headers.get("Location").substring("/k/".length());
        assertEquals("iPhone", store.findBySecret(secret).label);
        assertTrue(paired[0]);
        assertEquals(410, api.handle("GET", "/pair/" + code, ua(""), "").status);
    }
    @Test public void pairLabelsFromUserAgent() {
        String[][] cases = {{"iPad", "iPad"}, {"Linux; Android 14", "Android phone"}, {"curl", "Phone"}};
        for (String[] c : cases) {
            ApiResponse r = api.handle("GET", "/pair/" + codes.issue(), ua(c[0]), "");
            assertEquals(c[1], store.findBySecret(r.headers.get("Location").substring(3)).label);
        }
        ApiResponse r = api.handle("GET", "/pair/" + codes.issue(), null, "");
        assertEquals("Phone", store.findBySecret(r.headers.get("Location").substring(3)).label);
    }
    @Test public void expiredOrWrongCodeIs410() {
        String code = codes.issue();
        now += PairingCodes.TTL_MS + 1;
        assertEquals(410, api.handle("GET", "/pair/" + code, ua(""), "").status);
        ApiResponse expired = api.handle("GET", "/pair/nope", ua(""), "");
        assertEquals(410, expired.status);
        assertEquals("This pairing link has expired. Show the QR code again on the device you play on.", expired.body);
    }
    @Test public void pageNeedsValidSecret() {
        ApiResponse ok = api.handle("GET", "/k/" + phone.secret, noHeaders(), "");
        assertEquals(200, ok.status);
        assertEquals("<html>page</html>", ok.body);
        ApiResponse unknown = api.handle("GET", "/k/wrong", noHeaders(), "");
        assertEquals(403, unknown.status);
        assertEquals("This link doesn’t work any more. Pair the phone again from Opossum Play on the device you play on.", unknown.body);
    }
    @Test public void strictPathsAreNotFound() {
        ApiResponse wrong = api.handle("GET", "/k/", noHeaders(), "");
        assertEquals(404, wrong.status);
        assertEquals("There’s nothing at this address. Open the page you saved, or pair the phone again.", wrong.body);
        assertEquals(404, api.handle("GET", "/k/" + phone.secret + "/x", noHeaders(), "").status);
        assertEquals(404, api.handle("GET", "/pair/", noHeaders(), "").status);
        assertEquals(404, api.handle("GET", "/api/status/", key(phone), "").status);
        assertEquals(404, api.handle("POST", "/k/" + phone.secret, noHeaders(), "").status);
        assertEquals(404, api.handle("GET", "/api/text", key(phone), "").status);
        assertEquals(404, api.handle("POST", "/api/status", key(phone), "").status);
        assertEquals(404, api.handle("PUT", "/api/text", key(phone), json("a")).status);
        assertEquals(404, api.handle(null, null, null, null).status);
    }
    @Test public void statusReflectsStream() throws Exception {
        JSONObject waiting = new JSONObject(api.handle("GET", "/api/status", key(phone), "").body);
        assertEquals("waiting", waiting.getString("state"));
        JSONObject v = waiting.getJSONObject("voice");
        assertEquals(false, v.getBoolean("enabled"));
        assertEquals("off", v.getString("status"));
        assertEquals("", v.getString("detail"));
        hub.attach(sink);
        voice.setEnabled(true);
        voice.setStatus(VoiceTypingState.Status.SERVER_PROBLEM, "10.0.0.2:8000");
        ApiResponse r = api.handle("GET", "/api/status", key(phone), "");
        assertEquals("application/json", r.mimeType);
        JSONObject ready = new JSONObject(r.body);
        assertEquals("ready", ready.getString("state"));
        v = ready.getJSONObject("voice");
        assertEquals(true, v.getBoolean("enabled"));
        assertEquals("server_problem", v.getString("status"));
        assertEquals("10.0.0.2:8000", v.getString("detail"));
        voice.setStatus(VoiceTypingState.Status.MIC_PROBLEM, "no permission");
        v = new JSONObject(api.handle("GET", "/api/status", key(phone), "").body).getJSONObject("voice");
        assertEquals("mic_problem", v.getString("status"));
        assertEquals("no permission", v.getString("detail"));
    }
    @Test public void voiceToggleWorksWithoutStream() throws Exception {
        ApiResponse r = api.handle("POST", "/api/voice", key(phone), "{\"enabled\":true}");
        assertEquals(200, r.status);
        assertEquals("application/json", r.mimeType);
        JSONObject body = new JSONObject(r.body);
        assertEquals(true, body.getBoolean("ok"));
        assertEquals(true, body.getBoolean("enabled"));
        assertTrue(voice.isEnabled());
        r = api.handle("POST", "/api/voice", key(phone), "{\"enabled\":false}");
        assertEquals(200, r.status);
        assertEquals(false, new JSONObject(r.body).getBoolean("enabled"));
        assertFalse(voice.isEnabled());
        assertTrue(sink.events.isEmpty());
    }
    @Test public void voiceToggleNeedsKey() {
        assertEquals(401, api.handle("POST", "/api/voice", noHeaders(), "{\"enabled\":true}").status);
        assertEquals(401, api.handle("POST", "/api/voice", null, "{\"enabled\":true}").status);
        assertEquals(401, api.handle("POST", "/api/voice",
                Collections.singletonMap("x-pheme-key", "bad"), "{\"enabled\":true}").status);
        assertFalse(voice.isEnabled());
    }
    @Test public void voiceToggleBadBodyIs400() {
        for (String body : new String[]{"{}", "{\"enabled\":\"yes\"}", "{", "", null}) {
            assertEquals(String.valueOf(body), 400, api.handle("POST", "/api/voice", key(phone), body).status);
        }
        assertFalse(voice.isEnabled());
        assertEquals(404, api.handle("GET", "/api/voice", key(phone), "").status);
    }
    @Test public void missingOrBadKeyIs401AndTypesNothing() {
        hub.attach(sink);
        assertEquals(401, api.handle("GET", "/api/status", noHeaders(), "").status);
        assertEquals(401, api.handle("GET", "/api/status", null, "").status);
        assertEquals(401, api.handle("POST", "/api/text", noHeaders(), json("a")).status);
        assertEquals(401, api.handle("POST", "/api/text", Collections.singletonMap("x-pheme-key", "bad"), json("a")).status);
        assertEquals(401, api.handle("POST", "/api/key", null, "{\"key\":\"enter\"}").status);
        assertTrue(sink.events.isEmpty());
    }
    @Test public void textIsTypedWhenStreaming() {
        hub.attach(sink);
        ApiResponse r = api.handle("POST", "/api/text", key(phone), "{\"text\":\"a!\"}");
        assertEquals(200, r.status);
        assertEquals("{\"ok\":true}", r.body);
        assertEquals(Arrays.asList("key:65:false", "text:!"), sink.events);
    }
    @Test public void successfulTypingMarksUsed() {
        hub.attach(sink);
        now = 100_000;
        api.handle("POST", "/api/text", key(phone), json("a"));
        assertEquals(100_000, store.list().get(0).lastUsedMs);
    }
    @Test public void textWithoutStreamIs409() {
        ApiResponse r = api.handle("POST", "/api/text", key(phone), "{\"text\":\"a\"}");
        assertEquals(409, r.status);
        assertEquals("{\"error\":\"waiting\"}", r.body);
    }
    @Test public void tooLongTextIs413() {
        hub.attach(sink);
        assertEquals(413, api.handle("POST", "/api/text", key(phone), json("a".repeat(4001))).status);
        assertEquals(200, api.handle("POST", "/api/text", key(phone), json("a".repeat(4000))).status);
    }
    @Test public void badJsonOrMissingTextIs400() {
        hub.attach(sink);
        assertEquals(400, api.handle("POST", "/api/text", key(phone), "{").status);
        assertEquals(400, api.handle("POST", "/api/text", key(phone), "{}").status);
        assertEquals(400, api.handle("POST", "/api/text", key(phone), "{\"text\":5}").status);
        assertEquals(400, api.handle("POST", "/api/text", key(phone), null).status);
        assertTrue(sink.events.isEmpty());
    }
    @Test public void specialKeyIsPressedOrWaiting() {
        assertEquals(409, api.handle("POST", "/api/key", key(phone), "{\"key\":\"enter\"}").status);
        hub.attach(sink);
        assertEquals(200, api.handle("POST", "/api/key", key(phone), "{\"key\":\"enter\"}").status);
        assertEquals(1, sink.events.size());
    }
    @Test public void unknownSpecialKeyIs400() {
        hub.attach(sink);
        assertEquals(400, api.handle("POST", "/api/key", key(phone), "{\"key\":\"f13\"}").status);
        assertEquals(400, api.handle("POST", "/api/key", key(phone), "{}").status);
    }
    @Test public void winTabComboIsSent() {
        assertEquals(409, api.handle("POST", "/api/combo", key(phone), "{\"mods\":[\"win\"],\"key\":\"tab\"}").status);
        hub.attach(sink);
        assertEquals(200, api.handle("POST", "/api/combo", key(phone), "{\"mods\":[\"win\"],\"key\":\"tab\"}").status);
        assertEquals(200, api.handle("POST", "/api/combo", key(phone), "{\"mods\":[\"win\"],\"key\":\"X\"}").status);
        assertEquals(200, api.handle("POST", "/api/combo", key(phone), "{\"mods\":[\"ctrl\",\"shift\"],\"key\":\"esc\"}").status);
        assertEquals(200, api.handle("POST", "/api/combo", key(phone), "{\"mods\":[\"alt\"],\"key\":\"f4\"}").status);
        assertEquals(200, api.handle("POST", "/api/combo", key(phone), "{\"mods\":[\"win\"]}").status);
        assertEquals(Arrays.asList("combo:8:9", "combo:8:88", "combo:3:27", "combo:4:115", "combo:8:0"),
                sink.events);
    }
    @Test public void badComboIs400() {
        hub.attach(sink);
        String[] bodies = {"{", "{}", "{\"mods\":[]}", "{\"mods\":[\"hyper\"],\"key\":\"a\"}",
                "{\"mods\":\"win\",\"key\":\"a\"}", "{\"mods\":[\"win\"],\"key\":\"f13\"}",
                "{\"mods\":[\"win\"],\"key\":\"ab\"}", "{\"mods\":[\"win\"],\"key\":5}"};
        for (String b : bodies) assertEquals(b, 400, api.handle("POST", "/api/combo", key(phone), b).status);
        assertEquals(401, api.handle("POST", "/api/combo", noHeaders(), "{\"mods\":[\"win\"]}").status);
        assertTrue(sink.events.isEmpty());
    }
    @Test public void mouseEventsAreSentInOrder() {
        String body = "{\"events\":[{\"t\":\"move\",\"dx\":5,\"dy\":-3},{\"t\":\"down\",\"b\":\"left\"},"
                + "{\"t\":\"up\",\"b\":\"left\"},{\"t\":\"down\",\"b\":\"right\"},{\"t\":\"scroll\",\"v\":-120}]}";
        assertEquals(409, api.handle("POST", "/api/mouse", key(phone), body).status);
        hub.attach(sink);
        assertEquals(200, api.handle("POST", "/api/mouse", key(phone), body).status);
        assertEquals(Arrays.asList("move:5:-3", "down:1", "up:1", "down:3", "scroll:-120"), sink.events);
    }
    @Test public void badMouseBatchIs400AndSendsNothing() {
        hub.attach(sink);
        String[] bodies = {"{", "{}", "{\"events\":5}",
                "{\"events\":[{\"t\":\"move\",\"dx\":1,\"dy\":1},{\"t\":\"jump\"}]}",
                "{\"events\":[{\"t\":\"move\",\"dx\":1.5,\"dy\":1}]}",
                "{\"events\":[{\"t\":\"move\",\"dx\":99999,\"dy\":1}]}",
                "{\"events\":[{\"t\":\"move\",\"dx\":\"1\",\"dy\":1}]}",
                "{\"events\":[{\"t\":\"down\",\"b\":\"thumb\"}]}",
                "{\"events\":[{\"t\":\"scroll\"}]}"};
        for (String b : bodies) assertEquals(b, 400, api.handle("POST", "/api/mouse", key(phone), b).status);
        StringBuilder many = new StringBuilder("{\"events\":[");
        for (int i = 0; i <= PhoneKeyboardApi.MAX_MOUSE_EVENTS; i++) {
            if (i > 0) many.append(',');
            many.append("{\"t\":\"move\",\"dx\":1,\"dy\":1}");
        }
        many.append("]}");
        assertEquals(400, api.handle("POST", "/api/mouse", key(phone), many.toString()).status);
        assertEquals(401, api.handle("POST", "/api/mouse", noHeaders(), "{\"events\":[]}").status);
        assertTrue(sink.events.isEmpty());
    }
    @Test public void api_rejectsRemovedPhone() {
        store.remove(phone.id);
        assertEquals(401, api.handle("GET", "/api/status", key(phone), "").status);
        assertEquals(401, api.handle("POST", "/api/text", key(phone), "{\"text\":\"a\"}").status);
    }
    @Test public void unknownPathIs404() {
        assertEquals(404, api.handle("GET", "/etc/passwd", noHeaders(), "").status);
    }
}
