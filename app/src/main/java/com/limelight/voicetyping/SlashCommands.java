package com.limelight.voicetyping;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spoken chat commands. A message that starts with "slash", "backslash" or "barra" followed by a
 * word starts with that word as a slash command: "Slash W Marco, ciao." becomes
 * "/w Marco, ciao.". Repeated slash words count once ("Slash. Backslash P." is "/p"). Only the
 * start of a message is rewritten.
 */
public final class SlashCommands {
    private static final Pattern SPOKEN = Pattern.compile(
            "^\\s*(?:(?:back\\s*slash|slash|barra)[\\s\\p{P}]+)+([\\p{L}\\p{N}]+)[\\s\\p{P}]*(.*)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);

    private SlashCommands() {}

    /** The text with a spoken slash command at its start written as "/command"; else unchanged. */
    public static String rewrite(String text) {
        Matcher m = SPOKEN.matcher(text);
        if (!m.matches()) return text;
        String command = "/" + m.group(1).toLowerCase(Locale.ROOT);
        String rest = m.group(2).trim();
        return rest.isEmpty() ? command : command + " " + rest;
    }
}
