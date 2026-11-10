package com.limelight.voicetyping;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Spoken message keywords. A keyword counts only when it is the whole utterance, compared after
 * {@link #normalize(String)} with the spaces removed (case, punctuation and spacing ignored,
 * otherwise exact), so Whisper's "In via." still means "invia".
 */
public final class Keywords {
    /** What an utterance means as a command; {@link #NONE} for dictation. */
    public enum Command { OPEN_IT, OPEN_EN, SEND, CANCEL, UNDO, NONE }

    private static final Pattern PUNCTUATION = Pattern.compile("\\p{P}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** Normalized keyword to command. Send, discard and undo are recognised in both languages. */
    private static final Map<String, Command> COMMANDS;
    static {
        Map<String, Command> m = new HashMap<>();
        m.put("scrivi", Command.OPEN_IT);
        m.put("write", Command.OPEN_EN);
        m.put("right", Command.OPEN_EN);   // how Whisper often hears a lone "write"
        m.put("invia", Command.SEND);
        m.put("invio", Command.SEND);
        m.put("send", Command.SEND);
        m.put("annulla", Command.CANCEL);
        m.put("anulla", Command.CANCEL);   // spellings Whisper produces for a lone "annulla"
        m.put("annula", Command.CANCEL);
        m.put("anula", Command.CANCEL);
        m.put("cancel", Command.CANCEL);
        m.put("cancellaultima", Command.UNDO);
        m.put("undo", Command.UNDO);
        COMMANDS = Collections.unmodifiableMap(m);
    }

    private Keywords() {}

    /** Lower-cases, strips punctuation, collapses whitespace and trims. Null becomes "". */
    public static String normalize(String text) {
        if (text == null) return "";
        String s = text.toLowerCase(Locale.ROOT);
        s = PUNCTUATION.matcher(s).replaceAll("");
        return WHITESPACE.matcher(s).replaceAll(" ").trim();
    }

    /** Exact match of the whole normalized text, spaces removed, against the keywords. */
    public static Command classify(String text) {
        Command c = COMMANDS.get(normalize(text).replace(" ", ""));
        return c != null ? c : Command.NONE;
    }
}
