package com.limelight.streammenu;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.limelight.R;

import org.junit.Test;

import java.util.List;

public class SpecialKeysTest {
    private static String file(String... entries) {
        return "{\"data\":[" + String.join(",", entries) + "]}";
    }

    @Test
    public void builtIn_isTodaysList() {
        List<SpecialKeys.Entry> keys = SpecialKeys.builtIn();
        assertEquals(14, keys.size());
        assertEquals(R.string.game_menu_send_keys_esc, keys.get(0).label);
        assertArrayEquals(new short[]{0x1B}, keys.get(0).keys);
        assertEquals(R.string.game_menu_send_keys_alt_f4, keys.get(2).label);
        assertArrayEquals(new short[]{0xA4, 0x73}, keys.get(2).keys);
        assertArrayEquals(new short[]{0xA2, 0xA4, 0xA0, 0x7B}, keys.get(12).keys);
        assertArrayEquals(new short[]{0x5B, 0xA4, 0x42}, keys.get(13).keys);
    }

    @Test
    public void custom_hexAndNames() {
        SpecialKeys.Custom custom = SpecialKeys.custom(file("{\"name\":\"Copy\",\"keys\":[\"VK_LCONTROL\",\"0x43\"]}"));
        assertFalse(custom.skipped);
        assertEquals("Copy", custom.entries.get(0).name);
        assertArrayEquals(new short[]{0xA2, 0x43}, custom.entries.get(0).keys);
    }

    @Test
    public void custom_sameNameTwice_keepsBothInOrder() {
        SpecialKeys.Custom custom = SpecialKeys.custom(file("{\"name\":\"Save\",\"keys\":[\"0x74\"]}", "{\"name\":\"Save\",\"keys\":[\"0x75\"]}"));
        assertEquals(2, custom.entries.size());
        assertArrayEquals(new short[]{0x74}, custom.entries.get(0).keys);
        assertArrayEquals(new short[]{0x75}, custom.entries.get(1).keys);
    }

    @Test
    public void custom_badEntries_areLeftOut_andTheGoodOnesStay() {
        SpecialKeys.Custom custom = SpecialKeys.custom(file(
                "{\"name\":\"First\",\"keys\":[\"0x41\"]}",
                "{\"name\":\"Unknown name\",\"keys\":[\"VK_NOPE\"]}",
                "{\"name\":\"Not hex\",\"keys\":[\"0xZZ\"]}",
                "{\"name\":\"Too big\",\"keys\":[\"0x12345\"]}",
                "{\"name\":\"Negative\",\"keys\":[\"0x-1\"]}",
                "{\"name\":\"Neither\",\"keys\":[\"A\"]}",
                "{\"name\":\"No keys\",\"keys\":[]}",
                "{\"name\":\"Null keys\",\"keys\":null}",
                "{\"name\":\"Null key\",\"keys\":[null]}",
                "{\"name\":\"Wrong type\",\"keys\":\"0x41\"}",
                "null", "7",
                "{\"name\":\"Last\",\"keys\":[\"0x42\"]}"));
        assertTrue(custom.skipped);
        assertEquals(2, custom.entries.size());
        assertEquals("First", custom.entries.get(0).name);
        assertEquals("Last", custom.entries.get(1).name);
    }

    @Test
    public void custom_withoutAName_isNamedAfterItsKeys() {
        SpecialKeys.Custom custom = SpecialKeys.custom(file("{\"keys\":[\"VK_LCONTROL\",\"0x43\"]}"));
        assertFalse(custom.skipped);
        assertEquals("VK_LCONTROL + 0x43", custom.entries.get(0).name);
    }

    @Test
    public void custom_notAFile_isSkipped() {
        for (String json : new String[]{"hello {", "[]", "7", "{\"data\":7}"}) {
            SpecialKeys.Custom custom = SpecialKeys.custom(json);
            assertTrue(json, custom.skipped);
            assertTrue(json, custom.entries.isEmpty());
        }
    }

    @Test
    public void custom_nothingImported_isSilent() {
        for (String json : new String[]{null, "", "{}", "{\"data\":null}", "{\"data\":[]}"}) {
            SpecialKeys.Custom custom = SpecialKeys.custom(json);
            assertFalse(json, custom.skipped);
            assertTrue(json, custom.entries.isEmpty());
        }
    }
}
