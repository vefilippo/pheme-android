package com.limelight.streammenu;

import static com.limelight.binding.input.KeyboardTranslator.*;


import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.limelight.R;
import com.limelight.utils.KeyMapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The keys and combinations the menu can send: ours, and those from an imported file. */
public final class SpecialKeys {
    private SpecialKeys() {}

    public static final class Entry {
        /** Our name for it, or 0. */
        @StringRes
        public final int label;
        /** The name in the imported file, or null. */
        @Nullable
        public final String name;
        /** Windows key codes, in the order they go down. */
        public final short[] keys;

        private Entry(int label, @Nullable String name, int... keys) {
            this.label = label;
            this.name = name;
            this.keys = new short[keys.length];
            for (int i = 0; i < keys.length; i++) this.keys[i] = (short) keys[i];
        }
    }

    public static final class Custom {
        public final List<Entry> entries = new ArrayList<>();
        /** Something in the file couldn't be read and is missing from the entries. */
        public boolean skipped;
    }

    private static Entry ours(@StringRes int label, int... keys) {
        return new Entry(label, null, keys);
    }

    public static List<Entry> builtIn() {
        return Arrays.asList(
                ours(R.string.game_menu_send_keys_esc, VK_ESCAPE),
                ours(R.string.game_menu_send_keys_f11, VK_F11),
                ours(R.string.game_menu_send_keys_alt_f4, VK_LMENU, VK_F4),
                ours(R.string.game_menu_send_keys_alt_enter, VK_LMENU, VK_RETURN),
                ours(R.string.game_menu_send_keys_ctrl_v, VK_LCONTROL, VK_V),
                ours(R.string.game_menu_send_keys_win, VK_LWIN),
                ours(R.string.game_menu_send_keys_win_d, VK_LWIN, VK_D),
                ours(R.string.game_menu_send_keys_win_g, VK_LWIN, VK_G),
                ours(R.string.game_menu_send_keys_ctrl_alt_tab, VK_LCONTROL, VK_LMENU, VK_TAB),
                ours(R.string.game_menu_send_keys_shift_tab, VK_LSHIFT, VK_TAB),
                ours(R.string.game_menu_send_keys_win_shift_left, VK_LWIN, VK_LSHIFT, VK_LEFT),
                ours(R.string.game_menu_send_keys_ctrl_alt_shift_f1, VK_LCONTROL, VK_LMENU, VK_LSHIFT, VK_F1),
                ours(R.string.game_menu_send_keys_ctrl_alt_shift_f12, VK_LCONTROL, VK_LMENU, VK_LSHIFT, VK_F12),
                ours(R.string.stream_menu_keys_win_alt_b, VK_LWIN, VK_LMENU, VK_B));
    }

    /** Reads an imported file entry by entry, so that a bad one doesn't take the others with it. */
    public static Custom custom(@Nullable String json) {
        Custom custom = new Custom();
        JsonArray data;
        try {
            JsonElement file = json == null ? JsonNull.INSTANCE : JsonParser.parseString(json);
            if (file.isJsonNull()) return custom;
            JsonElement list = file.getAsJsonObject().get("data");
            if (list == null || list.isJsonNull()) return custom;
            data = list.getAsJsonArray();
        } catch (JsonParseException | IllegalStateException e) {
            custom.skipped = true;
            return custom;
        }
        for (JsonElement entry : data) {
            try {
                custom.entries.add(read(entry.getAsJsonObject()));
            } catch (RuntimeException | ReflectiveOperationException e) {
                custom.skipped = true;
            }
        }
        return custom;
    }

    private static Entry read(JsonObject entry) throws ReflectiveOperationException {
        JsonArray list = entry.getAsJsonArray("keys");
        if (list.size() == 0) throw new IllegalArgumentException("No keys");
        int[] keys = new int[list.size()];
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < keys.length; i++) {
            String key = list.get(i).getAsString();
            keys[i] = keyCode(key);
            names.append(i == 0 ? "" : " + ").append(key);
        }
        JsonElement name = entry.get("name");
        boolean named = name != null && !name.isJsonNull() && !name.getAsString().trim().isEmpty();
        return new Entry(0, named ? name.getAsString() : names.toString(), keys);
    }

    private static int keyCode(String key) throws ReflectiveOperationException {
        int code;
        if (key.startsWith("0x")) {
            code = Integer.parseInt(key.substring(2), 16);
        } else if (key.startsWith("VK_")) {
            code = KeyMapper.class.getDeclaredField(key).getInt(null);
        } else {
            throw new IllegalArgumentException("Unknown key: " + key);
        }
        if (code <= 0 || code > 0xFFFF) throw new IllegalArgumentException("Not a key: " + key);
        return code;
    }
}
