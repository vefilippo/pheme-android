package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.limelight.voicetyping.OverlayState.Mode;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class DictationMachineTest {
    private static final int SPEECH_MS = 600;
    private static final double LOUD = 1000;

    private static final class Recorder implements DictationMachine.Output {
        final List<OverlayState> states = new ArrayList<>();
        final List<String> sends = new ArrayList<>();

        @Override public void showOverlay(OverlayState s) { states.add(s); }
        @Override public void send(String text) { sends.add(text); }

        OverlayState last() { return states.get(states.size() - 1); }

        List<Mode> modesSince(int from) {
            List<Mode> m = new ArrayList<>();
            for (int i = from; i < states.size(); i++) m.add(states.get(i).mode);
            return m;
        }

        boolean shown(Mode mode, int from) { return modesSince(from).contains(mode); }
    }

    private Recorder out;
    private DictationMachine machine;

    @Before public void setUp() {
        out = new Recorder();
        machine = new DictationMachine(out);
    }

    private static TranscriptionResult confident(String text) {
        return new TranscriptionResult(text, "it", 0.1f, -0.2f, 1.2f);
    }

    /** Loud speech start, utterance end at endedAt, result 500 ms later. */
    private void say(String text, long endedAt) {
        say(text, endedAt, SPEECH_MS, LOUD, confident(text));
    }

    private void say(String text, long endedAt, int speechMs, double rms, TranscriptionResult r) {
        machine.onSpeechStart(endedAt - speechMs, rms >= SafetyGates.MIN_COMMAND_RMS);
        long seq = machine.onUtteranceQueued(endedAt, speechMs, rms);
        machine.onResult(seq, endedAt + 500, r);
    }

    /** Opens an Italian message at t=1000 (result applied at 1500) with the given phrases. */
    private void openWith(String... phrases) {
        say("scrivi", 1000);
        long t = 3000;
        for (String p : phrases) {
            say(p, t);
            t += 2000;
        }
    }

    @Test public void openWithScriviSetsItalian() {
        assertNull(machine.forcedLanguage());
        say("scrivi", 1000);
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("it", out.last().language);
        assertEquals("", out.last().text);
        assertEquals("it", machine.forcedLanguage());
    }

    @Test public void writeOpensEnglish() {
        say("Write.", 1000);
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("en", out.last().language);
        assertEquals("en", machine.forcedLanguage());
    }

    @Test public void dictationAppendsWithSpace() {
        openWith("ciao a tutti", " come va");
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao a tutti come va", out.last().text);
    }

    @Test public void spokenSlashCommandOnlyAtTheStartOfAMessage() {
        openWith("Barra P.", " ciao a tutti, barra p");
        assertEquals("/p ciao a tutti, barra p", out.last().text);
    }

    @Test public void slashCommandSplitOverTwoPhrases() {
        openWith("Slash.", "P.", "ciao a tutti");
        assertEquals("/p ciao a tutti", out.last().text);
    }

    @Test public void commandShapedCancelCountsWithoutConfidence() {
        openWith("ciao a tutti");
        int from = out.states.size();
        say("Anula.", 9000, SPEECH_MS, LOUD,
                new TranscriptionResult("Anula.", "it", 0.1f, -1.5f, 1.2f));
        assertTrue(out.modesSince(from).toString(), out.shown(Mode.CANCELLED, from));
    }

    @Test public void undoRemovesLastPhrase() {
        openWith("ciao a tutti", "come va", "cancella ultima");
        assertEquals("ciao a tutti", out.last().text);
        say("undo", 20_000);
        assertEquals("", out.last().text);
        say("undo", 22_000);
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("", out.last().text);
    }

    @Test public void transcribingShownWhileResultPending() {
        openWith();
        machine.onSpeechStart(4000, true);
        long seq = machine.onUtteranceQueued(5000, SPEECH_MS, LOUD);
        assertEquals(Mode.TRANSCRIBING, out.last().mode);
        machine.onResult(seq, 5500, confident("ciao"));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao", out.last().text);
    }

    @Test public void sendStartsCountdownThenSends() {
        openWith("ciao a tutti", "invia");
        long start = 5500; // "invia" result time
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        assertEquals(2, out.last().countdownSeconds);
        machine.tick(start + 999);
        assertEquals(2, out.last().countdownSeconds);
        machine.tick(start + 1000);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        assertEquals(1, out.last().countdownSeconds);
        assertTrue(out.sends.isEmpty());
        int from = out.states.size();
        machine.tick(start + 2000);
        assertEquals(1, out.sends.size());
        assertEquals("ciao a tutti", out.sends.get(0));
        List<Mode> modes = out.modesSince(from);
        assertEquals(Mode.SENT, modes.get(0));
        assertEquals(Mode.IDLE, out.last().mode);
        assertNull(machine.forcedLanguage());
        machine.tick(start + 5000);
        assertEquals(1, out.sends.size());
    }

    @Test public void speechDuringCountdownStopsSend() {
        openWith("ciao a tutti", "invia");
        machine.onSpeechStart(5800, true);
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(5500 + 2000);
        machine.tick(5500 + 5000);
        assertTrue(out.sends.isEmpty());
        assertEquals("ciao a tutti", out.last().text);
    }

    @Test public void quietSpeechDoesNotStopCountdown() {
        openWith("ciao a tutti", "invia");
        machine.onSpeechStart(5800, false);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        machine.tick(5500 + 2000);
        assertEquals(1, out.sends.size());
    }

    @Test public void annullaDuringMessageDiscards() {
        openWith("ciao a tutti");
        int from = out.states.size();
        say("annulla", 6000);
        assertTrue(out.shown(Mode.CANCELLED, from));
        assertEquals(Mode.IDLE, out.last().mode);
        machine.tick(100_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void cancelDuringCountdownDiscards() {
        openWith("ciao a tutti", "invia");
        int from = out.states.size();
        say("cancel", 7000); // its speech start stops the countdown, then the result discards
        assertTrue(out.shown(Mode.CANCELLED, from));
        assertEquals(Mode.IDLE, out.last().mode);
        machine.tick(100_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void sendKeywordAfterStoppedCountdownIsIgnoredUntilRepeated() {
        openWith("ciao a tutti", "invia");
        // Countdown running since 5500. Loud speech stops it; that utterance (queued during the
        // stop window) is "invia" again and must be ignored.
        machine.onSpeechStart(5700, true);
        assertEquals(Mode.OPEN, out.last().mode);
        long seq = machine.onUtteranceQueued(6300, SPEECH_MS, LOUD);
        int from = out.states.size();
        machine.onResult(seq, 6800, confident("invia"));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(10_000);
        assertTrue(out.sends.isEmpty());
        // A new "invia" said afterwards starts a fresh countdown.
        say("invia", 12_000);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        machine.tick(12_500 + 2000);
        assertEquals(1, out.sends.size());
        assertEquals("ciao a tutti", out.sends.get(0));
    }

    @Test public void sendQueuedDuringCountdownIsIgnored() {
        openWith("ciao a tutti", "invia");
        // Countdown since 5500. An utterance starts too quietly to stop it at its start; it
        // stops it when it ends, and the "invia" it turns out to be is not trusted.
        machine.onSpeechStart(5600, false);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        long send = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        assertEquals(Mode.TRANSCRIBING, out.last().mode);
        int from = out.states.size();
        machine.onResult(send, 6500, confident("invia"));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao a tutti", out.last().text);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void dictationQueuedDuringCountdownStopsItAndIsAppended() {
        openWith("ciao a tutti", "invia");
        machine.onSpeechStart(5600, false);
        long more = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.tick(5500 + 2000);
        assertTrue(out.sends.isEmpty());
        machine.onResult(more, 7600, confident("e poi"));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao a tutti e poi", out.last().text);
        // A new "invia" said afterwards sends the changed message after its own countdown.
        say("invia", 9000);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        machine.tick(9500 + 2000);
        assertEquals(1, out.sends.size());
        assertEquals("ciao a tutti e poi", out.sends.get(0));
    }

    @Test public void quietUtteranceDuringCountdownStopsIt() {
        openWith("ciao a tutti", "invia");
        machine.onSpeechStart(5600, false);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, 300);
        assertEquals(Mode.TRANSCRIBING, out.last().mode);
        machine.tick(5500 + 2000); // the countdown would have ended here
        assertTrue(out.sends.isEmpty());
        int from = out.states.size();
        machine.onResult(seq, 7600, confident("Grazie.")); // dropped: the message stays open
        assertTrue(out.shown(Mode.UNCLEAR, from));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao a tutti", out.last().text);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void untrustedCancelDuringCountdownStopsSend() {
        openWith("ciao a tutti", "invia");
        machine.onSpeechStart(5600, false);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, 300); // too quiet to be trusted
        int from = out.states.size();
        machine.onResult(seq, 6500, confident("annulla"));
        assertTrue(out.shown(Mode.UNCLEAR, from));
        assertFalse(out.shown(Mode.CANCELLED, from));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao a tutti", out.last().text);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void quietlyStartedTrustedCancelDuringCountdownDiscards() {
        openWith("ciao a tutti", "invia");
        machine.onSpeechStart(5600, false);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        int from = out.states.size();
        machine.onResult(seq, 6500, confident("annulla"));
        assertTrue(out.shown(Mode.CANCELLED, from));
        assertEquals(Mode.IDLE, out.last().mode);
        machine.tick(100_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void quietUtteranceAfterSendKeywordBeforeItsResultPreventsCountdown() {
        openWith("ciao a tutti");
        machine.onSpeechStart(5400, true);
        long send = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onSpeechStart(6500, false);
        long more = machine.onUtteranceQueued(7500, SPEECH_MS, 300);
        machine.onResult(send, 7600, confident("invia"));
        assertFalse(out.shown(Mode.COUNTDOWN, 0));
        machine.onResult(more, 8000, confident("annulla")); // untrusted: dropped
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void audioLostDuringCountdownStopsIt() {
        openWith("ciao a tutti", "invia");
        machine.onAudioLost(6000);
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(5500 + 2000);
        assertTrue(out.sends.isEmpty());
        // Its follow-up utterance can't send either.
        long seq = machine.onUtteranceQueued(6500, SPEECH_MS, LOUD);
        machine.onResult(seq, 7000, confident("invia"));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void audioLostOutsideCountdownChangesNothing() {
        machine.onAudioLost(500);
        assertTrue(out.states.isEmpty());
        openWith("ciao");
        machine.onAudioLost(6000);
        say("invia", 8000);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        machine.tick(8500 + 2000);
        assertEquals(1, out.sends.size());
    }

    @Test public void appliedListenerReportsEachUtterance() {
        List<String> applied = new ArrayList<>();
        machine.setAppliedListener((seq, what, trusted) -> applied.add(seq + ":" + what + ":" + trusted));
        say("ciao", 500); // idle, not a keyword
        say("scrivi", 1000);
        say("buongiorno a tutti", 3000, 1800, LOUD, confident("buongiorno a tutti"));
        say("Grazie.", 5000);
        say("invia", 7000, SPEECH_MS, 300, confident("invia"));
        say("invia", 9000);
        machine.onSpeechStart(9600, true);
        long cancel = machine.onUtteranceQueued(10_000, SPEECH_MS, LOUD);
        machine.onFailure(cancel, 10_500);
        assertEquals(Arrays.asList("1:IGNORED_IDLE:true", "2:OPEN:true",
                "3:DICTATION:false", "4:DROPPED:false", "5:REPEAT:false", "6:COUNTDOWN:true",
                "7:DROPPED:false"), applied);
    }

    @Test public void speechAfterSendKeywordBeforeItsResultPreventsCountdown() {
        openWith("ciao a tutti");
        machine.onSpeechStart(5400, true);
        long send = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onSpeechStart(6500, true); // user keeps talking after "invia"
        long more = machine.onUtteranceQueued(7500, 900, LOUD);
        machine.onResult(send, 7600, confident("invia"));
        assertEquals(Mode.TRANSCRIBING, out.last().mode);
        int from = out.states.size();
        machine.onResult(more, 8000, confident("invia"));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void emptySendShowsNothingToSend() {
        openWith();
        int from = out.states.size();
        say("invia", 4000);
        assertTrue(out.shown(Mode.NOTHING_TO_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(7000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void untrustedSendShowsRepeat() {
        openWith("ciao");
        int from = out.states.size();
        say("invia", 6000, SPEECH_MS, LOUD, new TranscriptionResult("invia", "it", 0.7f, -0.2f, 1.2f));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        say("invia", 8000, 1600, LOUD, confident("invia"));
        say("invia", 10_000, SPEECH_MS, 300, confident("invia"));
        say("invia", 12_000, SPEECH_MS, LOUD, new TranscriptionResult("invia", "it", Float.NaN, -0.2f, 1.2f));
        List<Mode> modes = out.modesSince(from);
        int repeats = 0;
        for (Mode m : modes) if (m == Mode.REPEAT_SEND) repeats++;
        assertEquals(4, repeats);
        assertFalse(modes.contains(Mode.COUNTDOWN));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao", out.last().text);
        machine.tick(15_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void hallucinationIgnored() {
        openWith("ciao");
        int from = out.states.size();
        say("Grazie.", 6000);
        assertTrue(out.shown(Mode.UNCLEAR, from));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao", out.last().text);
    }

    @Test public void lowConfidenceDictationShowsUnclear() {
        openWith("ciao");
        int from = out.states.size();
        say("come va", 6000, 2000, LOUD, new TranscriptionResult("come va", "it", 0.1f, -1.5f, 1.2f));
        assertTrue(out.shown(Mode.UNCLEAR, from));
        assertEquals("ciao", out.last().text);
    }

    @Test public void longConfidentDictationIsAppended() {
        openWith();
        say("una frase lunga", 9000, 5000, 400, confident("una frase lunga"));
        assertEquals("una frase lunga", out.last().text);
    }

    @Test public void silenceDiscardsAfter30s() {
        say("scrivi", 1000); // opened at 1500
        machine.tick(1500 + 29_999);
        assertEquals(Mode.OPEN, out.last().mode);
        int from = out.states.size();
        machine.tick(1500 + 30_000);
        assertTrue(out.shown(Mode.CANCELLED_SILENCE, from));
        assertEquals(Mode.IDLE, out.last().mode);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void silenceMeasuredFromLastUtterance() {
        openWith("ciao"); // "ciao" ended at 3000
        machine.tick(3000 + 29_999);
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(3000 + 30_000);
        assertEquals(Mode.IDLE, out.last().mode);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void speechStartKeepsMessageOpen() {
        say("scrivi", 1000); // opened at 1500
        machine.onSpeechStart(1500 + 20_000, false);
        machine.tick(1500 + 30_000);
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(1500 + 20_000 + 30_000);
        assertEquals(Mode.IDLE, out.last().mode);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void overlayStateTextIsNeverNull() {
        OverlayState s = new OverlayState(Mode.IDLE, null, null, 0);
        assertEquals("", s.text);
        assertTrue(s.sameAs(new OverlayState(Mode.IDLE, null, "", 0)));
    }

    @Test public void staleResultIsDroppedWithQuestionMark() {
        openWith("ciao");
        machine.onSpeechStart(5000, true);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        int from = out.states.size();
        machine.onResult(seq, 6000 + 10_001, confident("come va"));
        assertTrue(out.shown(Mode.UNCLEAR, from));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao", out.last().text);
    }

    @Test public void failedEarlierPhraseMakesBufferedSendRepeat() {
        openWith("buongiorno");
        machine.onSpeechStart(5400, true);
        long seq1 = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onSpeechStart(6400, true);
        long seq2 = machine.onUtteranceQueued(7000, SPEECH_MS, LOUD);
        int from = out.states.size();
        machine.onFailure(seq1, 7200);
        machine.onResult(seq2, 7500, confident("invia"));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("buongiorno", out.last().text);
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void bufferedSendBehindHallucinationIsRepeated() {
        openWith("buongiorno");
        machine.onSpeechStart(5400, true);
        long seq1 = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onSpeechStart(6400, true);
        long seq2 = machine.onUtteranceQueued(7000, SPEECH_MS, LOUD);
        int from = out.states.size();
        machine.onResult(seq2, 7500, confident("invia"));
        machine.onResult(seq1, 7600, confident("Grazie."));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        machine.tick(20_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void lostEarlierResultTimeoutMakesBufferedSendRepeat() {
        openWith("buongiorno");
        machine.onSpeechStart(5400, true);
        machine.onUtteranceQueued(6000, SPEECH_MS, LOUD); // "ciao", never resolves
        machine.onSpeechStart(6400, true);
        long seq2 = machine.onUtteranceQueued(7000, SPEECH_MS, LOUD);
        machine.onResult(seq2, 7500, confident("invia"));
        int from = out.states.size();
        machine.tick(6000 + 10_001);
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(30_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void lateAppliedSendIsRepeated() {
        openWith("ciao");
        machine.onSpeechStart(5400, true);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        int from = out.states.size();
        machine.onResult(seq, 6000 + 10_001, confident("invia"));
        assertTrue(out.shown(Mode.REPEAT_SEND, from));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(30_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void staleSendIsNeverApplied() {
        openWith("ciao");
        machine.onSpeechStart(5000, true);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onResult(seq, 6000 + 10_001, confident("invia"));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(30_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void missingResultTimesOutWithoutBlocking() {
        openWith("ciao");
        machine.onSpeechStart(5000, true);
        long lost = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onSpeechStart(6500, true);
        long next = machine.onUtteranceQueued(7000, SPEECH_MS, LOUD);
        machine.onResult(next, 7500, confident("come va"));
        assertEquals("ciao", out.last().text);
        machine.tick(6000 + 10_001);
        assertEquals("ciao come va", out.last().text);
        machine.onResult(lost, 16_500, confident("invia"));
        assertEquals(Mode.OPEN, out.last().mode);
        machine.tick(25_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void resultsAppliedInUtteranceOrder() {
        openWith();
        machine.onSpeechStart(3400, true);
        long seq1 = machine.onUtteranceQueued(4000, SPEECH_MS, LOUD);
        machine.onSpeechStart(4400, true);
        long seq2 = machine.onUtteranceQueued(5000, SPEECH_MS, LOUD);
        assertTrue(seq2 > seq1);
        int from = out.states.size();
        machine.onResult(seq2, 5500, confident("invia"));
        assertFalse(out.shown(Mode.COUNTDOWN, from));
        assertEquals("", out.last().text);
        machine.onResult(seq1, 6000, confident("ciao"));
        List<Mode> modes = out.modesSince(from);
        assertEquals(Mode.COUNTDOWN, out.last().mode);
        assertEquals("ciao", out.last().text);
        assertTrue(modes.indexOf(Mode.OPEN) >= 0);
        assertTrue(modes.indexOf(Mode.OPEN) < modes.indexOf(Mode.COUNTDOWN));
        machine.tick(6000 + 2000);
        assertEquals(1, out.sends.size());
        assertEquals("ciao", out.sends.get(0));
    }

    @Test public void failureSkipsSeqWithoutBlocking() {
        openWith("ciao");
        machine.onSpeechStart(5400, true);
        long seq1 = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.onSpeechStart(6400, true);
        long seq2 = machine.onUtteranceQueued(7000, SPEECH_MS, LOUD);
        machine.onResult(seq2, 7500, confident("come va"));
        assertEquals("ciao", out.last().text);
        machine.onFailure(seq1, 7600);
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("ciao come va", out.last().text);
    }

    @Test public void resetDuringCountdownTypesNothing() {
        openWith("ciao a tutti", "invia");
        machine.reset();
        assertEquals(Mode.IDLE, out.last().mode);
        assertNull(machine.forcedLanguage());
        machine.tick(5500 + 2000);
        machine.tick(100_000);
        assertTrue(out.sends.isEmpty());
    }

    @Test public void resultsForSeqsBeforeResetAreIgnored() {
        openWith("ciao");
        machine.onSpeechStart(5400, true);
        long seq = machine.onUtteranceQueued(6000, SPEECH_MS, LOUD);
        machine.reset();
        machine.onResult(seq, 6500, confident("scrivi"));
        assertEquals(Mode.IDLE, out.last().mode);
        say("scrivi", 8000);
        assertEquals(Mode.OPEN, out.last().mode);
        assertEquals("", out.last().text);
    }

    @Test public void idleLongSpeechNotTranscribed() {
        assertFalse(machine.shouldTranscribe(1600));
        assertTrue(machine.shouldTranscribe(1500));
        say("scrivi", 1000);
        assertTrue(machine.shouldTranscribe(1600));
        assertTrue(machine.shouldTranscribe(20_000));
    }

    @Test public void idleNonKeywordIgnoredSilently() {
        int from = out.states.size();
        say("ciao", 1000);
        assertTrue(out.modesSince(from).isEmpty());
        assertNull(machine.forcedLanguage());
        say("invia", 3000);
        say("Grazie.", 5000);
        assertTrue(out.modesSince(from).isEmpty());
        assertTrue(out.sends.isEmpty());
    }

    @Test public void untrustedOpenKeywordIgnored() {
        say("scrivi", 1000, 2000, LOUD, confident("scrivi"));
        say("scrivi", 3000, SPEECH_MS, 300, confident("scrivi"));
        assertTrue(out.states.isEmpty());
        assertNull(machine.forcedLanguage());
    }
}
