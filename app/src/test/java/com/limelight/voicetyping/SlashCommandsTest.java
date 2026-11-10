package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class SlashCommandsTest {
    @Test public void spokenSlashBecomesTheCommand() {
        // "/p" as faster-whisper large-v3 wrote it on the dongle
        assertEquals("/p", SlashCommands.rewrite("Backslash P"));
        assertEquals("/p", SlashCommands.rewrite("Slash P."));
        assertEquals("/g", SlashCommands.rewrite("Barra G."));
        assertEquals("/party", SlashCommands.rewrite("back slash party"));
        // "slash" and "p" heard as two phrases, the second one misheard (seen on the dongle)
        assertEquals("/p", SlashCommands.rewrite("Slash. Backslash P."));
        assertEquals("/p ciao", SlashCommands.rewrite("Slash. P. ciao"));
    }

    @Test public void textAfterTheCommandIsKept() {
        assertEquals("/w Marco, ciao.", SlashCommands.rewrite("Slash W Marco, ciao."));
        assertEquals("/w Marco ciao", SlashCommands.rewrite("Barra, W, Marco ciao"));
    }

    @Test public void otherTextIsUnchanged() {
        assertEquals("Dai, ci vediamo dopo.", SlashCommands.rewrite("Dai, ci vediamo dopo."));
        assertEquals("la barra della vita", SlashCommands.rewrite("la barra della vita"));
        assertEquals("Barracuda!", SlashCommands.rewrite("Barracuda!"));
        assertEquals("/p", SlashCommands.rewrite("/p"));
        assertEquals("Slash.", SlashCommands.rewrite("Slash."));
    }
}
