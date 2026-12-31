package com.limelight.streammenu;

import static com.limelight.streammenu.StreamMenuModel.Id.*;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.limelight.streammenu.StreamMenuModel.Effect;
import com.limelight.streammenu.StreamMenuModel.Id;
import com.limelight.streammenu.StreamMenuModel.Level;
import com.limelight.streammenu.StreamMenuModel.Section;
import com.limelight.streammenu.StreamMenuModel.SectionId;

import org.junit.Test;

import java.util.ArrayList;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class StreamMenuModelTest {
    static StreamMenuState tv() {
        StreamMenuState s = new StreamMenuState();
        s.gameName = "Star Courier";
        s.pcName = "Living-room PC";
        s.connected = true;
        s.mouseModeAllowed = true;
        s.tv = true;
        s.voiceCorner = "Top right";
        return s;
    }

    static StreamMenuState tvWithHeadset() {
        StreamMenuState s = tv();
        s.headsetConnected = s.drivingHeadset = true;
        s.headsetPercent = 60;
        return s;
    }

    static StreamMenuState phone() {
        StreamMenuState s = tv();
        s.tv = false;
        s.touch = true;
        return s;
    }

    private static List<Id> items(StreamMenuState state) {
        List<Id> all = new ArrayList<>();
        for (Section section : StreamMenuModel.sections(state)) {
            assertFalse(section.id + " is empty", section.items.isEmpty());
            all.addAll(section.items);
        }
        return all;
    }

    private static List<Id> items(StreamMenuState state, SectionId id) {
        for (Section section : StreamMenuModel.sections(state)) {
            if (section.id == id) return section.items;
        }
        return Collections.emptyList();
    }

    @Test
    public void tiles_soundOnlyWithAHeadset() {
        assertEquals(Arrays.asList(SOUND, FIX_PICTURE, STATS, PHONE, MORE, LEAVE), StreamMenuModel.tiles(tvWithHeadset()));
        assertEquals(Arrays.asList(FIX_PICTURE, STATS, PHONE, MORE, LEAVE), StreamMenuModel.tiles(tv()));
    }

    @Test
    public void tiles_fixPictureOnlyWhileConnected() {
        StreamMenuState s = tv();
        s.connected = false;
        assertEquals(Arrays.asList(STATS, PHONE, MORE, LEAVE), StreamMenuModel.tiles(s));
    }

    @Test
    public void sections_onATv() {
        List<SectionId> ids = new ArrayList<>();
        for (Section section : StreamMenuModel.sections(tvWithHeadset())) ids.add(section.id);
        assertEquals(Arrays.asList(SectionId.CLIPBOARD, SectionId.SOUND_AND_VOICE, SectionId.PICTURE,
                SectionId.KEYBOARD_AND_MOUSE, SectionId.PC), ids);
        assertEquals(Arrays.asList(CLIPBOARD_GET, CLIPBOARD_SEND, HEADSET_VOLUME, ZOOM, SEND_KEYS, MOUSE_MODE, SHOW_KEYBOARD,
                FULL_KEYBOARD, TASK_MANAGER, PC_COMMANDS, QUIT), items(tvWithHeadset()));
    }

    @Test
    public void sections_onAPhone() {
        List<Id> items = items(phone());
        assertEquals(Arrays.asList(ZOOM, ROTATE), items(phone(), SectionId.PICTURE));
        assertEquals(Arrays.asList(GAMEPAD, VIRTUAL_KEYS, FLOATING_BUTTON, TOUCH_SENSITIVITY), items(phone(), SectionId.TOUCH));
        assertFalse(items.contains(HEADSET_VOLUME));
    }

    @Test
    public void externalDisplay_noGamepadNoRotate() {
        StreamMenuState s = phone();
        s.externalDisplay = true;
        assertEquals(Collections.singletonList(ZOOM), items(s, SectionId.PICTURE));
        assertEquals(Arrays.asList(VIRTUAL_KEYS, FLOATING_BUTTON, TOUCH_SENSITIVITY), items(s, SectionId.TOUCH));
    }

    @Test
    public void volume_onlyWhileTheAppPlaysToTheHeadset() {
        StreamMenuState s = tvWithHeadset();
        s.soundOnTv = true;
        assertFalse(items(s).contains(HEADSET_VOLUME));
        s = tvWithHeadset();
        s.drivingHeadset = false;
        assertFalse(items(s).contains(HEADSET_VOLUME));
    }

    @Test
    public void voiceBadge_onlyWhileVoiceTypingIsOn() {
        StreamMenuState s = tv();
        assertFalse(items(s).contains(VOICE_BADGE));
        s.voiceTypingOn = true;
        assertEquals(Collections.singletonList(VOICE_BADGE), items(s, SectionId.SOUND_AND_VOICE));
    }

    @Test
    public void inputOnlyApp_hasNoMouseMode() {
        StreamMenuState s = tv();
        s.mouseModeAllowed = false;
        assertFalse(items(s).contains(MOUSE_MODE));
    }

    @Test
    public void controllerMouse_onlyWhenAControllerOpenedIt() {
        StreamMenuState s = tv();
        assertFalse(items(s).contains(CONTROLLER_MOUSE));
        s.openedByController = true;
        assertTrue(items(s, SectionId.KEYBOARD_AND_MOUSE).contains(CONTROLLER_MOUSE));
    }

    @Test
    public void noCommands_stillHasTheEntry_whichExplains() {
        assertTrue(items(tv()).contains(PC_COMMANDS));
    }

    @Test
    public void everyActionIsReachableSomewhere() {
        StreamMenuState s = phone();
        s.headsetConnected = s.drivingHeadset = s.voiceTypingOn = s.openedByController = true;
        Set<Id> all = EnumSet.noneOf(Id.class);
        all.addAll(StreamMenuModel.tiles(s));
        all.addAll(items(s));
        assertEquals(EnumSet.allOf(Id.class), all);
    }

    @Test
    public void nothingIsOfferedTwice() {
        StreamMenuState s = phone();
        s.headsetConnected = s.drivingHeadset = s.voiceTypingOn = s.openedByController = true;
        List<Id> all = new ArrayList<>(StreamMenuModel.tiles(s));
        all.addAll(items(s));
        assertEquals(EnumSet.copyOf(all).size(), all.size());
    }

    @Test
    public void more_opensAndCloses() {
        StreamMenuModel m = new StreamMenuModel(tv());
        assertEquals(Level.ROW, m.level());
        assertEquals(Effect.SHOW, m.pick(MORE));
        assertEquals(Level.EXPANDED, m.level());
        assertEquals(Effect.SHOW, m.pick(MORE));
        assertEquals(Level.ROW, m.level());
    }

    @Test
    public void back_listThenExpandedThenRowThenClosed() {
        for (Id list : new Id[]{SEND_KEYS, MOUSE_MODE, PC_COMMANDS}) {
            StreamMenuModel m = new StreamMenuModel(tv());
            m.pick(MORE);
            assertEquals(Effect.SHOW, m.pick(list));
            assertEquals(Level.LIST, m.level());
            assertEquals(list, m.subject());
            assertTrue(m.back());
            assertEquals(Level.EXPANDED, m.level());
            assertTrue(m.back());
            assertEquals(Level.ROW, m.level());
            assertFalse(m.back());
        }
    }

    @Test
    public void volume_isALevel() {
        StreamMenuModel m = new StreamMenuModel(tvWithHeadset());
        m.pick(MORE);
        assertEquals(Effect.SHOW, m.pick(HEADSET_VOLUME));
        assertEquals(Level.VOLUME, m.level());
        assertTrue(m.back());
        assertEquals(Level.EXPANDED, m.level());
    }

    @Test
    public void volume_goesAwayWithItsHeadset() {
        StreamMenuModel m = new StreamMenuModel(tvWithHeadset());
        m.pick(MORE);
        m.pick(HEADSET_VOLUME);
        m.update(tvWithHeadset());
        assertEquals(Level.VOLUME, m.level());
        m.update(tv());
        assertEquals(Level.EXPANDED, m.level());
    }

    @Test
    public void quit_asksFirst() {
        StreamMenuModel m = new StreamMenuModel(tv());
        m.pick(MORE);
        assertEquals(Effect.SHOW, m.pick(QUIT));
        assertEquals(Level.QUESTION, m.level());
        assertEquals(QUIT, m.subject());
        assertTrue(m.back());
        assertEquals(Level.EXPANDED, m.level());
    }

    @Test
    public void command_asksFirst_andBackIsTheList() {
        StreamMenuState s = tv();
        s.pcCommands = Arrays.asList("Sleep", "Restart");
        StreamMenuModel m = new StreamMenuModel(s);
        m.pick(MORE);
        m.pick(PC_COMMANDS);
        assertEquals(Effect.SHOW, m.pickRow(1));
        assertEquals(Level.QUESTION, m.level());
        assertEquals(PC_COMMANDS, m.subject());
        assertEquals(1, m.position());
        assertTrue(m.back());
        assertEquals(Level.LIST, m.level());
        assertEquals(PC_COMMANDS, m.subject());
    }

    @Test
    public void otherRows_close() {
        for (Id list : new Id[]{SEND_KEYS, MOUSE_MODE}) {
            StreamMenuModel m = new StreamMenuModel(tv());
            m.pick(MORE);
            m.pick(list);
            assertEquals(Effect.CLOSE, m.pickRow(0));
        }
    }

    @Test
    public void onlySoundAndStatsStayOpen() {
        StreamMenuModel m = new StreamMenuModel(tvWithHeadset());
        for (Id id : Id.values()) {
            Effect effect = new StreamMenuModel(tvWithHeadset()).pick(id);
            if (id == SOUND || id == STATS) assertEquals(id.name(), Effect.STAY, effect);
            else if (EnumSet.of(MORE, SEND_KEYS, MOUSE_MODE, PC_COMMANDS, HEADSET_VOLUME, QUIT).contains(id)) assertEquals(id.name(), Effect.SHOW, effect);
            else assertEquals(id.name(), Effect.CLOSE, effect);
        }
        m.pick(STATS);
        assertEquals(Level.ROW, m.level());
    }

    static StreamMenuState copy(StreamMenuState state) {
        StreamMenuState copy = new StreamMenuState();
        try {
            for (Field field : StreamMenuState.class.getFields()) field.set(copy, field.get(state));
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
        copy.pcCommands = new ArrayList<>(state.pcCommands);
        return copy;
    }

    @Test
    public void state_isEqualOnlyWhenEveryFieldIs() throws Exception {
        assertEquals(tvWithHeadset(), copy(tvWithHeadset()));
        for (Field field : StreamMenuState.class.getFields()) {
            StreamMenuState other = copy(tvWithHeadset());
            Object value = field.get(other);
            if (value instanceof Boolean) field.set(other, !(Boolean) value);
            else if (value instanceof Integer) field.set(other, (Integer) value + 1);
            else if (field.getType() == String.class) field.set(other, value + "x");
            else field.set(other, Collections.singletonList("other"));
            assertNotEquals(field.getName(), tvWithHeadset(), other);
        }
    }
}
