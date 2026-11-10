package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;

import com.limelight.voicetyping.Keywords.Command;

import org.junit.Test;

public class KeywordsTest {
    @Test public void sendIgnoresCaseAndPunctuation() {
        assertEquals(Command.SEND, Keywords.classify("Invia."));
        assertEquals(Command.SEND, Keywords.classify("  SEND! "));
    }

    @Test public void openKeywordsSetTheLanguage() {
        assertEquals(Command.OPEN_IT, Keywords.classify("scrivi"));
        assertEquals(Command.OPEN_EN, Keywords.classify("Write"));
    }

    @Test public void cancelAndUndoInBothLanguages() {
        assertEquals(Command.CANCEL, Keywords.classify("annulla"));
        assertEquals(Command.CANCEL, Keywords.classify("Cancel."));
        assertEquals(Command.UNDO, Keywords.classify("cancella ultima"));
        assertEquals(Command.UNDO, Keywords.classify("Undo"));
    }

    @Test public void keywordMustBeTheWholePhrase() {
        assertEquals(Command.NONE, Keywords.classify("gli ho detto di inviare la mail"));
        assertEquals(Command.NONE, Keywords.classify("invia il messaggio"));
        assertEquals(Command.NONE, Keywords.classify("scrivi ciao a tutti"));
    }

    @Test public void emptyAndNullAreNone() {
        assertEquals(Command.NONE, Keywords.classify(""));
        assertEquals(Command.NONE, Keywords.classify(null));
    }
}
