package com.limelight.streammenu;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;

/** What the menu over the game offers, and where in it the user is. */
public final class StreamMenuModel {
    public enum Id {
        // Tiles
        SOUND, FIX_PICTURE, STATS, PHONE, MORE, LEAVE,
        // Under More
        CLIPBOARD_GET, CLIPBOARD_SEND,
        HEADSET_VOLUME, VOICE_BADGE,
        ZOOM, ROTATE,
        SEND_KEYS, MOUSE_MODE, SHOW_KEYBOARD, FULL_KEYBOARD, TASK_MANAGER, CONTROLLER_MOUSE,
        GAMEPAD, VIRTUAL_KEYS, FLOATING_BUTTON, TOUCH_SENSITIVITY,
        PC_COMMANDS, QUIT
    }

    public enum SectionId { CLIPBOARD, SOUND_AND_VOICE, PICTURE, KEYBOARD_AND_MOUSE, TOUCH, PC }

    public static final class Section {
        public final SectionId id;
        public final List<Id> items;

        Section(SectionId id, List<Id> items) {
            this.id = id;
            this.items = Collections.unmodifiableList(items);
        }
    }

    public enum Level { ROW, EXPANDED, LIST, VOLUME, QUESTION }

    /** What the screen does after a pick. */
    public enum Effect {
        /** Runs it and shows the new state. */
        STAY,
        /** Shows the level the model is at now. */
        SHOW,
        /** Closes the menu, then runs it. */
        CLOSE
    }

    private static final class Place {
        final Level level;
        /** What was picked to get here. */
        final Id subject;
        /** The row it is about, or -1. */
        final int position;

        Place(Level level, Id subject, int position) {
            this.level = level;
            this.subject = subject;
            this.position = position;
        }
    }

    private final Deque<Place> places = new ArrayDeque<>();
    private StreamMenuState state;

    public StreamMenuModel(StreamMenuState state) {
        this.state = state;
        places.push(new Place(Level.ROW, null, -1));
    }

    public static List<Id> tiles(StreamMenuState state) {
        List<Id> tiles = new ArrayList<>();
        if (state.headsetConnected) tiles.add(Id.SOUND);
        if (state.connected) tiles.add(Id.FIX_PICTURE);
        Collections.addAll(tiles, Id.STATS, Id.PHONE, Id.MORE, Id.LEAVE);
        return tiles;
    }

    public static List<Section> sections(StreamMenuState state) {
        List<Section> sections = new ArrayList<>();
        for (SectionId section : SectionId.values()) {
            List<Id> items = items(section, state);
            if (!items.isEmpty()) sections.add(new Section(section, items));
        }
        return sections;
    }

    private static List<Id> items(SectionId section, StreamMenuState state) {
        List<Id> items = new ArrayList<>();
        switch (section) {
            case CLIPBOARD:
                Collections.addAll(items, Id.CLIPBOARD_GET, Id.CLIPBOARD_SEND);
                break;
            case SOUND_AND_VOICE:
                // With the sound on the TV the headset stays open, for its wheel, but has no volume to set
                if (state.drivingHeadset && !state.soundOnTv) items.add(Id.HEADSET_VOLUME);
                if (state.voiceTypingOn) items.add(Id.VOICE_BADGE);
                break;
            case PICTURE:
                items.add(Id.ZOOM);
                if (!state.externalDisplay && !state.tv) items.add(Id.ROTATE);
                break;
            case KEYBOARD_AND_MOUSE:
                items.add(Id.SEND_KEYS);
                if (state.mouseModeAllowed) items.add(Id.MOUSE_MODE);
                Collections.addAll(items, Id.SHOW_KEYBOARD, Id.FULL_KEYBOARD, Id.TASK_MANAGER);
                if (state.openedByController) items.add(Id.CONTROLLER_MOUSE);
                break;
            case TOUCH:
                if (state.touch) {
                    if (!state.externalDisplay) items.add(Id.GAMEPAD);
                    Collections.addAll(items, Id.VIRTUAL_KEYS, Id.FLOATING_BUTTON, Id.TOUCH_SENSITIVITY);
                }
                break;
            case PC:
                Collections.addAll(items, Id.PC_COMMANDS, Id.QUIT);
                break;
        }
        return items;
    }

    public Level level() {
        return places.peek().level;
    }

    /** The action the current list, volume or question belongs to; MORE when expanded, null in the row. */
    public Id subject() {
        return places.peek().subject;
    }

    /** The row the current question is about, or -1. */
    public int position() {
        return places.peek().position;
    }

    /** A tile or an action. */
    public Effect pick(Id id) {
        switch (id) {
            case SOUND:
            case STATS:
                return Effect.STAY;
            case MORE:
                if (level() == Level.ROW) return show(Level.EXPANDED, id, -1);
                back();
                return Effect.SHOW;
            case SEND_KEYS:
            case MOUSE_MODE:
            case PC_COMMANDS:
                return show(Level.LIST, id, -1);
            case HEADSET_VOLUME:
                return show(Level.VOLUME, id, -1);
            case QUIT:
                return show(Level.QUESTION, id, -1);
            default:
                return Effect.CLOSE;
        }
    }

    /** A row of the current list. */
    public Effect pickRow(int position) {
        return subject() == Id.PC_COMMANDS ? show(Level.QUESTION, Id.PC_COMMANDS, position) : Effect.CLOSE;
    }

    private Effect show(Level level, Id subject, int position) {
        places.push(new Place(level, subject, position));
        return Effect.SHOW;
    }

    /** One level up. False if there is none: the menu closes. */
    public boolean back() {
        if (places.size() == 1) return false;
        places.pop();
        return true;
    }

    /** The stream changed. Leaves a level whose action is gone, such as the volume of an unplugged headset. */
    public void update(StreamMenuState state) {
        this.state = state;
        EnumSet<Id> offered = EnumSet.copyOf(tiles(state));
        for (Section section : sections(state)) offered.addAll(section.items);
        while (subject() != null && !offered.contains(subject())) places.pop();
    }

    public StreamMenuState state() {
        return state;
    }
}
