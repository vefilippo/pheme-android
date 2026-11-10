package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.phonekeyboard.SpecialKey;
import com.limelight.phonekeyboard.TextSplitter;
import com.limelight.phonekeyboard.TypingAction;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class VoiceTypingEngineTest {
    /** 40 ms of 48 kHz audio, like the capture loop's USB buffers. */
    private static final int CHUNK = 1920;
    private static final short LOUD = 3000;
    /** Speech for the energy detector, but below SafetyGates.MIN_COMMAND_RMS. */
    private static final short QUIET_SPEECH = 450;
    private static final TypingAction ENTER = TypingAction.key(SpecialKey.ENTER.vk(), false);

    /** Answers transcriptions in call order: a result, or null to throw an IOException. */
    private class ScriptedTranscriber implements VoiceTypingEngine.Transcriber {
        final Deque<TranscriptionResult> script = new ArrayDeque<>();
        final List<String> languages = new ArrayList<>();
        final List<String> prompts = new ArrayList<>();
        int calls;
        /** How long each request takes on the test clock. */
        long latencyMs;

        ScriptedTranscriber then(TranscriptionResult r) {
            script.add(r);
            return this;
        }

        ScriptedTranscriber thenFail() {
            script.add(FAIL);
            return this;
        }

        @Override
        public TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt)
                throws IOException {
            calls++;
            now += latencyMs;
            languages.add(lang);
            prompts.add(prompt);
            TranscriptionResult r = script.poll();
            if (r == null) throw new AssertionError("unexpected transcription " + calls);
            if (r == FAIL) throw new IOException("HTTP 503");
            return r;
        }
    }

    private static final TranscriptionResult FAIL = new TranscriptionResult("", null, null, null, null);

    private static TranscriptionResult ok(String text) {
        return new TranscriptionResult(text, "it", 0.1f, -0.2f, 1.2f);
    }

    private static TranscriptionResult old(String text) {
        return new TranscriptionResult(text, "it", null, null, null);
    }

    private long now = 1_000_000;
    private ScriptedTranscriber transcriber;
    private final List<List<TypingAction>> typed = new ArrayList<>();
    private final List<OverlayState> shown = new ArrayList<>();
    private VoiceTypingState state;
    private VoiceTypingEngine engine;
    private final List<String> logLines = new ArrayList<>();
    private final Handler logHandler = new Handler() {
        @Override public void publish(LogRecord r) { logLines.add(r.getMessage()); }
        @Override public void flush() {}
        @Override public void close() {}
    };

    @Before public void setUp() {
        Logger.getLogger("com.limelight.LimeLog").addHandler(logHandler);
        SharedPreferences prefs = ((Context) ApplicationProvider.getApplicationContext())
                .getSharedPreferences("test_voice_engine", 0);
        prefs.edit().clear().commit();
        state = new VoiceTypingState(prefs);
        state.setEnabled(true);
        transcriber = new ScriptedTranscriber();
        DictationMachine.Output overlay = new DictationMachine.Output() {
            @Override public void showOverlay(OverlayState s) { shown.add(s); }
            @Override public void send(String text) { throw new AssertionError("overlay never sends"); }
        };
        engine = new VoiceTypingEngine(new EnergySpeechDetector(), transcriber,
                actions -> typed.add(new ArrayList<>(actions)), state, overlay, () -> now, false);
        engine.start();
    }

    @After public void tearDown() {
        Logger.getLogger("com.limelight.LimeLog").removeHandler(logHandler);
    }

    private List<String> utteranceLogs() {
        List<String> lines = new ArrayList<>();
        for (String l : logLines) if (l.startsWith("Voice typing utterance:")) lines.add(l);
        return lines;
    }

    /** Queues {@code ms} of constant audio through the tap, 40 ms per chunk, without draining. */
    private void queueAudio(int ms, short value) {
        short[] chunk = new short[CHUNK];
        Arrays.fill(chunk, value);
        for (int t = 0; t < ms; t += 40) {
            now += 40;
            engine.tap().onPcm(chunk, CHUNK);
        }
    }

    /** Pushes {@code ms} of constant audio through the tap, 40 ms per chunk, draining as it goes. */
    private void audio(int ms, short value) {
        short[] chunk = new short[CHUNK];
        Arrays.fill(chunk, value);
        for (int t = 0; t < ms; t += 40) {
            now += 40;
            engine.tap().onPcm(chunk, CHUNK);
            engine.drainForTest();
        }
    }

    /** One spoken phrase: speech, then enough silence to end the utterance. */
    private void say(int speechMs) {
        audio(speechMs, LOUD);
        audio(1000, (short) 0);
    }

    private void advance(long ms) {
        now += ms;
        engine.drainForTest();
    }

    private static List<TypingAction> message(String text, boolean enterFirst) {
        List<TypingAction> expected = new ArrayList<>();
        if (enterFirst) expected.add(ENTER);
        expected.addAll(TextSplitter.split(text));
        expected.add(ENTER);
        return expected;
    }

    private void openAndDictate(String text) {
        transcriber.then(ok("scrivi")).then(ok(text)).then(ok("invia"));
        say(600);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
        say(1200);
        say(600);
    }

    @Test public void fullFlowSendsMessage() {
        openAndDictate("ciao a tutti");
        assertTrue(typed.isEmpty());
        advance(2000);
        assertEquals(1, typed.size());
        assertEquals(message("ciao a tutti", false), typed.get(0));
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
        assertEquals(Arrays.asList(null, "it", "it"), transcriber.languages);
        assertEquals(Arrays.asList(WhisperClient.PROMPT_IT, WhisperClient.PROMPT_IT,
                WhisperClient.PROMPT_IT), transcriber.prompts);
    }

    @Test public void sendTypesEnterTextEnterInOneTask() {
        engine.setEnterFirst(true);
        openAndDictate("è già finito, andiamo!");
        advance(2000);
        assertEquals(1, typed.size());
        assertEquals(message("è già finito, andiamo!", true), typed.get(0));
    }

    @Test public void englishMessageUsesEnglishPrompt() {
        transcriber.then(ok("write")).then(ok("hello"));
        say(600);
        say(800);
        assertEquals(Arrays.asList(null, "en"), transcriber.languages);
        assertEquals(WhisperClient.PROMPT_EN, transcriber.prompts.get(1));
    }

    @Test public void disableMidCountdownTypesNothing() {
        openAndDictate("ciao a tutti");
        assertEquals(OverlayState.Mode.COUNTDOWN, shown.get(shown.size() - 1).mode);
        engine.stop();
        advance(5000);
        audio(1000, (short) 0);
        assertTrue(typed.isEmpty());
        assertEquals(OverlayState.Mode.IDLE, shown.get(shown.size() - 1).mode);
        assertEquals(VoiceTypingState.Status.WAITING_FOR_STREAM, state.status());
    }

    @Test public void loudSpeechDuringCountdownStopsSend() {
        openAndDictate("ciao a tutti");
        transcriber.then(ok("annulla"));
        say(400);
        advance(3000);
        assertTrue(typed.isEmpty());
        assertEquals(OverlayState.Mode.IDLE, shown.get(shown.size() - 1).mode);
    }

    /** Speech that starts below the loudness minimum and turns loud stops the countdown. */
    @Test public void rampedOnsetStopsCountdown() {
        openAndDictate("ciao a tutti");
        assertEquals(OverlayState.Mode.COUNTDOWN, shown.get(shown.size() - 1).mode);
        audio(160, (short) 400); // speech for the detector, too quiet to stop the send
        assertEquals(OverlayState.Mode.COUNTDOWN, shown.get(shown.size() - 1).mode);
        audio(200, LOUD);
        // Stopped at the first loud frame, while the utterance is still going on.
        assertEquals(OverlayState.Mode.OPEN, shown.get(shown.size() - 1).mode);
        transcriber.then(ok("e poi"));
        audio(1000, (short) 0);
        advance(3000);
        assertTrue(typed.isEmpty());
    }

    /** The worker looks at all queued audio before the tick that would end the countdown. */
    @Test public void queuedLoudSpeechIsProcessedBeforeExpiringTick() {
        openAndDictate("ciao a tutti");
        assertEquals(OverlayState.Mode.COUNTDOWN, shown.get(shown.size() - 1).mode);
        queueAudio(200, (short) 0);
        queueAudio(400, LOUD);
        now += 2000; // the worker lagged: the countdown has expired by the time it runs
        engine.workerPassForTest();
        assertEquals(0, engine.queuedChunksForTest());
        assertTrue(typed.isEmpty());
        assertEquals(OverlayState.Mode.OPEN, shown.get(shown.size() - 1).mode);
    }

    @Test public void droppedAudioDuringCountdownStopsIt() {
        openAndDictate("ciao a tutti");
        short[] silence = new short[CHUNK];
        for (int i = 0; i <= VoiceTypingEngine.PCM_QUEUE_CHUNKS; i++) {
            engine.tap().onPcm(silence, CHUNK); // one more than fits: the oldest is dropped
        }
        now += 2000;
        engine.workerPassForTest();
        assertTrue(typed.isEmpty());
        assertEquals(OverlayState.Mode.OPEN, shown.get(shown.size() - 1).mode);
    }

    @Test public void countdownStillSendsAfterWorkerPassWithSilence() {
        openAndDictate("ciao a tutti");
        queueAudio(400, (short) 0);
        now += 2000;
        engine.workerPassForTest();
        assertEquals(1, typed.size());
    }

    @Test public void quietSpeechDoesNotStopCountdown() {
        openAndDictate("ciao a tutti");
        audio(120, QUIET_SPEECH); // too short to become an utterance
        audio(200, (short) 0);
        advance(2000);
        assertEquals(1, typed.size());
    }

    @Test public void restartAfterStopWorks() {
        openAndDictate("ciao a tutti");
        engine.stop();
        engine.start();
        openAndDictate("di nuovo");
        advance(2000);
        assertEquals(1, typed.size());
        assertEquals(message("di nuovo", false), typed.get(0));
    }

    /** Game calls start() on an existing engine after a quick off/on toggle. */
    @Test public void startIsIdempotentAndResumesAStoppedEngine() {
        transcriber.then(ok("scrivi"));
        say(600);
        engine.start(); // already running: the open message is kept
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
        engine.stop();
        engine.start(); // stopped by the switch listener: listening again, fresh message state
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
        openAndDictate("ancora");
        advance(2000);
        assertEquals(message("ancora", false), typed.get(0));
    }

    @Test public void serverErrorShowsProblemAndKeepsListening() {
        transcriber.thenFail();
        say(600);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
        assertEquals("HTTP 503", state.detail());
        // The next phrase ends 1.6 s later, after the 1 s backoff: it is transcribed.
        transcriber.then(ok("scrivi"));
        say(600);
        assertEquals(2, transcriber.calls);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
    }

    @Test public void backoffSkipsPhrasesWhileFailuresContinue() {
        transcriber.thenFail().thenFail();
        say(600);
        say(600); // after the 1 s backoff: tried, fails again; backoff is now 2 s
        assertEquals(2, transcriber.calls);
        say(600); // ends 1.6 s after the second failure: not sent
        assertEquals(2, transcriber.calls);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
        transcriber.then(ok("scrivi"));
        say(600);
        assertEquals(3, transcriber.calls);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
    }

    @Test public void oldServerSetsTooOld() {
        transcriber.then(old("ciao")).then(old("scrivi")).then(old("ciao")).then(old("invia"));
        say(600); // idle, not a keyword
        assertEquals(VoiceTypingState.Status.SERVER_TOO_OLD, state.status());
        say(600);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status()); // message wins
        say(800);
        say(600);
        advance(2000);
        assertEquals(1, typed.size()); // it still works
        assertEquals(VoiceTypingState.Status.SERVER_TOO_OLD, state.status());
    }

    @Test public void serverProblemWinsOverOpenMessage() {
        transcriber.then(ok("scrivi")).thenFail();
        say(600);
        say(800);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
    }

    /** A running engine keeps its problem line; a new run clears it and shows the next one. */
    @Test public void problemDisplayClearedOnlyByANewRun() {
        List<Boolean> problems = new ArrayList<>();
        engine.setProblemDisplay(problems::add);
        transcriber.thenFail();
        say(600);
        assertEquals(Arrays.asList(true), problems);
        engine.start(); // already running: nothing changes
        assertEquals(Arrays.asList(true), problems);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
        engine.stop();
        engine.start();
        assertEquals(Arrays.asList(true, false), problems);
        transcriber.thenFail();
        say(600);
        assertEquals(Arrays.asList(true, false, true), problems);
    }

    @Test public void logsOneTuningLinePerUtteranceWithoutText() {
        transcriber.latencyMs = 300;
        say(3000); // long speech while idle: never sent
        openAndDictate("ciao a tutti");
        advance(2000);
        List<String> lines = utteranceLogs();
        assertEquals(4, lines.size());
        assertTrue(lines.get(0), lines.get(0).contains("outcome=ignored-idle"));
        assertTrue(lines.get(0), lines.get(0).contains("sent=no"));
        assertTrue(lines.get(0), lines.get(0).contains("latency=none"));
        assertTrue(lines.get(1), lines.get(1).contains("outcome=open"));
        assertTrue(lines.get(1), lines.get(1).matches(
                ".*speech=\\d+ms rms=\\d+ onsetRms=\\d+ loudAt=0ms .*"));
        assertTrue(lines.get(1), lines.get(1).contains("sent=yes"));
        assertTrue(lines.get(1), lines.get(1).contains("trusted=yes"));
        assertTrue(lines.get(1), lines.get(1).contains("latency=300ms"));
        assertTrue(lines.get(2), lines.get(2).contains("outcome=dictation"));
        assertTrue(lines.get(2), lines.get(2).contains("trusted=yes"));
        assertTrue(lines.get(3), lines.get(3).contains("outcome=countdown"));
        for (String l : logLines) {
            assertFalse(l, l.contains("ciao") || l.contains("scrivi") || l.contains("invia"));
        }
    }

    @Test public void logsFailedAndSkippedUtterances() {
        transcriber.thenFail().thenFail();
        say(600);
        say(600); // after the 1 s backoff: tried, fails again
        say(600); // within the 2 s backoff: not sent
        List<String> lines = utteranceLogs();
        assertEquals(3, lines.size());
        assertTrue(lines.get(0), lines.get(0).contains("sent=yes"));
        assertTrue(lines.get(0), lines.get(0).contains("outcome=dropped"));
        assertTrue(lines.get(0), lines.get(0).contains("trusted=no"));
        assertTrue(lines.get(2), lines.get(2).contains("sent=no"));
        assertTrue(lines.get(2), lines.get(2).contains("outcome=dropped"));
        assertTrue(lines.get(2), lines.get(2).contains("latency=none"));
    }

    @Test public void problemDisplayFollowsServerProblem() {
        List<Boolean> problems = new ArrayList<>();
        engine.setProblemDisplay(problems::add);
        transcriber.thenFail().then(ok("ciao")).then(ok("ciao"));
        say(600);
        say(600);
        say(600);
        assertEquals(Arrays.asList(true, false), problems);
    }

    @Test public void idleLongSpeechNeverSentToServer() {
        say(3000);
        assertEquals(0, transcriber.calls);
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
    }

    @Test public void chunkQueueDropsOldestWhenFull() {
        short[] chunk = new short[CHUNK];
        for (int i = 0; i < VoiceTypingEngine.PCM_QUEUE_CHUNKS + 10; i++) {
            chunk[0] = (short) i;
            engine.tap().onPcm(chunk, CHUNK);
        }
        assertEquals(VoiceTypingEngine.PCM_QUEUE_CHUNKS, engine.queuedChunksForTest());
        assertEquals(10, engine.oldestQueuedChunkForTest()[0]);
    }

    @Test public void tapIgnoredWhileStopped() {
        engine.stop();
        engine.tap().onPcm(new short[CHUNK], CHUNK);
        assertEquals(0, engine.queuedChunksForTest());
    }

    /** A transcriber that finds its server: each find answers from {@code finds} (true = found). */
    private final class FindingTranscriber extends ScriptedTranscriber
            implements VoiceTypingEngine.ServerFinder {
        final Deque<Boolean> finds = new ArrayDeque<>();
        int findCalls;
        boolean found;
        /** The next failed transcription loses the server, like a connection error. */
        boolean loseOnFailure;

        @Override public void findServer() throws IOException {
            findCalls++;
            Boolean f = finds.poll();
            if (f == null) throw new AssertionError("unexpected find " + findCalls);
            found = f;
            if (!found) throw new IOException("Whisper server not found on pc");
        }

        @Override public boolean hasServer() {
            return found;
        }

        @Override public String searchNote() {
            return "Searching on pc";
        }

        @Override public TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt)
                throws IOException {
            try {
                return super.transcribe(pcm16k, lang, prompt);
            } catch (IOException e) {
                if (loseOnFailure) found = false;
                throw e;
            }
        }
    }

    private FindingTranscriber startWithFinder(boolean... finds) {
        engine.stop();
        FindingTranscriber f = new FindingTranscriber();
        for (boolean b : finds) f.finds.add(b);
        transcriber = f;
        DictationMachine.Output overlay = new DictationMachine.Output() {
            @Override public void showOverlay(OverlayState s) { shown.add(s); }
            @Override public void send(String text) { throw new AssertionError("overlay never sends"); }
        };
        engine = new VoiceTypingEngine(new EnergySpeechDetector(), f,
                actions -> typed.add(new ArrayList<>(actions)), state, overlay, () -> now, false);
        engine.start();
        return f;
    }

    @Test public void serverIsFoundWhenARunStarts() {
        FindingTranscriber f = startWithFinder(true);
        advance(0);
        assertEquals(1, f.findCalls);
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
        f.then(ok("scrivi"));
        say(600);
        assertEquals(1, f.findCalls);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
    }

    @Test public void serverNotFoundShowsProblemAndRetriesWithBackoff() {
        List<Boolean> problems = new ArrayList<>();
        FindingTranscriber f = startWithFinder(false, false, true);
        engine.setProblemDisplay(problems::add);
        advance(0);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
        assertEquals("Whisper server not found on pc", state.detail());
        advance(500);
        assertEquals(1, f.findCalls); // still in the 1 s backoff
        advance(600);
        assertEquals(2, f.findCalls); // backoff now 2 s
        advance(1500);
        assertEquals(2, f.findCalls);
        advance(600);
        assertEquals(3, f.findCalls);
        assertEquals(VoiceTypingState.Status.LISTENING, state.status());
        assertEquals(Arrays.asList(true, false), problems);
    }

    @Test public void utteranceWhileServerNotFoundIsNotSent() {
        FindingTranscriber f = startWithFinder(false, false);
        advance(0);
        audio(600, LOUD);
        audio(1000, (short) 0); // the phrase ends inside the second backoff (1 s..3 s)
        assertEquals(0, f.calls);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
    }

    @Test public void lostServerIsFoundAgainBeforeTheNextUtterance() {
        FindingTranscriber f = startWithFinder(true, true);
        f.loseOnFailure = true;
        advance(0);
        f.thenFail();
        say(600);
        assertEquals(VoiceTypingState.Status.SERVER_PROBLEM, state.status());
        assertEquals(1, f.findCalls);
        f.then(ok("scrivi"));
        say(600); // after the 1 s backoff: found again, then transcribed
        assertEquals(2, f.findCalls);
        assertEquals(2, f.calls);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
    }

    @Test public void httpErrorKeepsTheServer() {
        FindingTranscriber f = startWithFinder(true);
        advance(0);
        f.thenFail().then(ok("scrivi"));
        say(600);
        say(600);
        assertEquals(1, f.findCalls);
        assertEquals(2, f.calls);
        assertEquals(VoiceTypingState.Status.MESSAGE_OPEN, state.status());
    }
}
