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

    @Test public void spacesInsideAKeywordAreIgnored() {
        // faster-whisper large-v3 writes a lone "invia" as "In via." (seen on the dongle)
        assertEquals(Command.SEND, Keywords.classify("In via."));
        assertEquals(Command.CANCEL, Keywords.classify("An nulla"));
        assertEquals(Command.UNDO, Keywords.classify("cancellaultima"));
    }

    @Test public void commonMisspellingsAreKeywords() {
        assertEquals(Command.SEND, Keywords.classify("Invio."));
        assertEquals(Command.CANCEL, Keywords.classify("Anulla."));
        assertEquals(Command.CANCEL, Keywords.classify("Annula!"));
        assertEquals(Command.CANCEL, Keywords.classify("Anula."));
        // "write" alone comes back as "Right." (seen on the dongle); opening never sends
        assertEquals(Command.OPEN_EN, Keywords.classify("Right."));
    }

    @Test public void nearbyWordsAreNotKeywords() {
        assertEquals(Command.NONE, Keywords.classify("Invita."));
        assertEquals(Command.NONE, Keywords.classify("Inviare."));
        assertEquals(Command.NONE, Keywords.classify("Nulla."));
        assertEquals(Command.NONE, Keywords.classify("In vista."));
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
