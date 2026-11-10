package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.phonekeyboard.SpecialKey;
import com.limelight.phonekeyboard.TextSplitter;
import com.limelight.phonekeyboard.TypingAction;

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
    private static final class ScriptedTranscriber implements VoiceTypingEngine.Transcriber {
        final Deque<TranscriptionResult> script = new ArrayDeque<>();
        final List<String> languages = new ArrayList<>();
        final List<String> prompts = new ArrayList<>();
        int calls;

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

    @Before public void setUp() {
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
}
