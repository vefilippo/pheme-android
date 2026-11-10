# Voice Typing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Keyword-driven voice dictation ("scrivi" … "invia") from the TV's headset mic into PC game chat, transcribed by the user's own Whisper server, toggled from the phone keyboard page.

**Architecture:** The Whisper server (Python, `C:\claude\meetingCoPilot`) gains optional forced-language/prompt/temperature fields, confidence values in the response, and no recording for `pheme-voice` requests. In Pheme (Android, `C:\claude\Artemis`, package `com.limelight.voicetyping`), pure-Java units do the logic: downsampling, VAD segmentation, keyword matching, safety gates, the dictation state machine. Thin Android pieces wire them up: a tap on `MicrophoneCaptureManager`, a Silero VAD detector, an OkHttp client, the overlay, phone page routes and settings. Typing goes through the existing `PhoneKeyboardHub`.

**Tech Stack:** Android Java (the existing `app/` module style), OkHttp 4.12.0 (already a dependency), ONNX Runtime Android + Silero VAD v5, Robolectric/JUnit 4, NanoHTTPD page routes; Python 3.12, FastAPI, faster-whisper, pytest.

**Spec:** `docs/superpowers/specs/2026-11-10-voice-typing-design.md`. Read it before any task.

## Global Constraints

- Target device: Chromecast with Google TV, Android 14, **armeabi-v7a**, quad-core Cortex-A55, 2 GB RAM. Voice typing must not cause stream video drops or stutter. The capture thread must never block on voice typing work.
- APK growth: a few MB per ABI split, not tens.
- Android tests: `./gradlew.bat :app:testNonRoot_gameDebugUnitTest --tests "com.limelight.voicetyping.*"` (plus the full suite before the final task). They must stay green.
- Server tests: `cd C:\claude\meetingCoPilot && py -3 -m pytest tests/server -q`, using the repo's own venv if one exists. The whole default suite (`py -3 -m pytest -q`) stays green.
- UI strings live in `app/src/main/res/values/strings.xml` and `values-it/strings.xml`, English and Italian.
- Transcript text is **never logged** in Pheme; lengths only. Audio is never stored by Pheme.
- Server requests: `POST /v1/audio/transcriptions`, multipart field `file` (16 kHz mono 16-bit WAV), header `x-client-name: pheme-voice`, `Authorization: Bearer <token>` only when a token is set.
- Keywords: open IT `scrivi`, open EN `write`; send `invia`/`send`; discard `annulla`/`cancel`; undo `cancella ultima`/`undo`. Send, discard and undo work in both languages.
- Timings and thresholds (tunable constants, one place each): countdown 2000 ms; silence discard 30 s; stale result 10 s; command speech 250–1500 ms; idle utterances sent only if speech ≤ 1500 ms; gates `no_speech_prob ≤ 0.5`, `avg_logprob ≥ −0.8`, `compression_ratio ≤ 2.4`; VAD start 0.5 / end 0.35; pre-roll 300 ms; post-pad 250 ms; end silence 700 ms; min utterance 250 ms; max utterance 20 s.
- Voice typing **enabled** is persisted and stays on until switched off on the page: across streams, app restarts and reboots. Listening happens only while a stream runs.
- Commits end with:
  ```
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_0192gToVeM4vaNwhWeHZoVxy
  ```
  Artemis work is on branch `voice-typing`. meetingCoPilot work goes on a new branch `pheme-voice` from `main`. Push only when the user asks, and Artemis only to the `fork` remote.

## Review Focus

1. **Speech while a phrase is still being transcribed when "invia" lands.** Results apply in utterance order, and the send keyword arrives only after earlier dictation is appended. Test: `DictationMachineTest.resultsAppliedInUtteranceOrder` (Task 4).
2. **The stream ends, or voice typing is switched off, mid-countdown or mid-message.** Nothing is typed, and state resets to idle. Tests: `DictationMachineTest.resetDuringCountdownTypesNothing` (Task 4), `VoiceTypingEngineTest.disableMidCountdownTypesNothing` (Task 9).
3. **Old server with no confidence fields.** Keywords still work, confidence gates are skipped, the countdown still applies, and the page reports "server too old for safety checks". Tests: `SafetyGatesTest.missingConfidencePassesWhenServerIsOld` (Task 3), `WhisperClientTest.oldServerResponseHasNullConfidence` (Task 5).
4. **The Whisper server is down or slow.** No crash or blocked capture, the overlay shows the problem, retries back off, and a result later than 10 s is dropped with "?". Tests: `VoiceTypingEngineTest.serverErrorShowsProblemAndKeepsListening`, `DictationMachineTest.staleResultIsDroppedWithQuestionMark` (Tasks 9, 4).
5. **Accents and punctuation in Italian dictation** ("è già finito, andiamo!") arrive intact and in order, between the two Enters. Test: `VoiceTypingEngineTest.sendTypesEnterTextEnterInOneTask` (Task 9).

---

## Part A: Whisper server (`C:\claude\meetingCoPilot`)

> **Delegated (user's decision):** Tasks 1–2 are implemented by the meeting-copilot developer, tracked in https://github.com/vefilippo/meeting-copilot/issues/2. Don't implement them in this run. Pheme tasks 3–9 work against the current server (no confidence, so SERVER_TOO_OLD). Task 10 waits for the issue to be deployed.

### Task 1: Dictation options and confidence in the transcription endpoint

**Files:**
- Modify: `solution/copilot/stt/engine.py` (add `DictationResult`, `WhisperEngine.transcribe_dictation`)
- Modify: `solution/server/whisper_server.py:87-128` (`transcriptions` route)
- Test: `tests/server/test_whisper_server.py`, `tests/stt/` (engine test with a fake model, following the existing stt test style)

**Interfaces:**
- Produces (HTTP): new optional form fields `language` (`it`|`en`), `prompt` (str), `temperature` (float). When **any** of them is present **and** the engine has `transcribe_dictation`, the response is the old object plus `"no_speech_prob": float, "avg_logprob": float, "compression_ratio": float`. Otherwise the response is byte-for-byte the old shape. An unknown `language` value gives 400.
- Produces (Python): `@dataclass DictationResult(text: str, language: str, no_speech_prob: float, avg_logprob: float, compression_ratio: float)` and `WhisperEngine.transcribe_dictation(pcm16: bytes, language: str | None, prompt: str, temperature: float) -> DictationResult`.

- [ ] **Step 1: Create branch.** `git switch -c pheme-voice` in `C:\claude\meetingCoPilot`.
- [ ] **Step 2: Write failing endpoint tests** in `tests/server/test_whisper_server.py`, with a `FakeDictationEngine` that records its arguments and returns `DictationResult("ciao", "it", 0.1, -0.3, 1.2)`:
  - `test_dictation_fields_forward_to_engine`: post with `data={"language": "it", "prompt": "Chat di gioco", "temperature": "0"}`. Assert the engine got `("it", "Chat di gioco", 0.0)` and the JSON has `no_speech_prob == 0.1`, `avg_logprob == -0.3`, `compression_ratio == 1.2`, `text == "ciao"`.
  - `test_language_absent_passes_none`: post with only `prompt`. Assert the engine got `language is None`.
  - `test_bad_language_is_400`: `language="fr"` gives 400.
  - `test_plain_request_keeps_old_shape`: the existing `test_transcription_endpoint_returns_verbose_json` assertion, unchanged, against `FakeDictationEngine` (no dictation fields means the old path).
  - `test_dictation_fields_with_old_engine_keep_old_shape`: `FakeEngine` (no `transcribe_dictation`) plus `language="it"` gives the old shape and 200.
- [ ] **Step 3: Run the tests.** `py -3 -m pytest tests/server/test_whisper_server.py -q`. Expected: the new tests FAIL.
- [ ] **Step 4: Implement the route change.** `language: str = Form(default="")`, `prompt: str = Form(default="")`, `temperature: str = Form(default="")`. Dictation mode is `any((language, prompt, temperature)) and hasattr(engine, "transcribe_dictation")`. Keep `record(...)` working, with `confidence=None` in dictation mode.
- [ ] **Step 5: Write the failing engine test** `test_transcribe_dictation_forces_language_and_reports_worst_segment`. Use a fake faster-whisper model whose `transcribe` returns two segments with `no_speech_prob` 0.2 and 0.6, `avg_logprob` −0.2 and −0.4, and `compression_ratio` 1.1 and 2.0. Assert:
  - the model was called with `language="it"`, `initial_prompt="p"`, `temperature=0.0`, `beam_size=1`, `vad_filter=False`, `condition_on_previous_text=False`
  - the result has `no_speech_prob == 0.6` (max), `avg_logprob == -0.3` (mean), `compression_ratio == 2.0` (max)
  - `language=None` calls `_detect` first
  - zero segments give `DictationResult("", lang, 1.0, 0.0, 0.0)`
  - audio shorter than `MIN_SAMPLES` returns that empty result without calling the model.
- [ ] **Step 6: Implement `transcribe_dictation`** next to `transcribe_detailed`, under the same `self._lock`. `temperature` is passed as a single float, so there is no fallback ladder.
- [ ] **Step 7: Run the tests.** `py -3 -m pytest tests/server tests/stt -q`. Expected: PASS. Then run the default suite, `py -3 -m pytest -q`. Expected: PASS.
- [ ] **Step 8: Commit.** `git add solution/copilot/stt/engine.py solution/server/whisper_server.py tests/` and commit as "server: optional dictation options and confidence for transcriptions".

### Task 2: Don't keep voice typing audio or text

**Files:**
- Modify: `solution/server/whisper_server.py` (`record()`)
- Test: `tests/server/test_whisper_server.py`

**Interfaces:**
- Produces: requests with header `x-client-name: pheme-voice` are not passed to `ctx.store.save`. The record given to `ctx.tracker.seen` has `text=""`, with timings, `audio_s`, language and confidence kept.

- [ ] **Step 1: Write failing tests**, following `test_request_is_recorded_with_timings(tmp_path)`:
  - `test_pheme_voice_audio_is_not_stored`: after a `pheme-voice` post, the store directory has no saved clip for that request id.
  - `test_pheme_voice_text_is_blank_in_panel`: `/api/status` `requests[0]["text"] == ""`, `client_name == "pheme-voice"`, and `audio_s` is about 1.0.
  - `test_other_clients_still_recorded`: a post without the header is stored with text "ciao", as before.
- [ ] **Step 2: Run the tests.** Expected: the first two FAIL.
- [ ] **Step 3: Implement.** In `record()`, `private = rec.client_name == "pheme-voice"`. Build `rec` with `text="" if private else text`, call `tracker.seen(rec)`, and skip `store.save` when private. A constant `PRIVATE_CLIENT = "pheme-voice"` sits at module top.
- [ ] **Step 4: Run** `py -3 -m pytest -q`. Expected: PASS.
- [ ] **Step 5: Commit.** "server: don't keep audio or text for pheme-voice requests".
- [ ] **Step 6: Deploy note.** Tell the user the installed server (`%LOCALAPPDATA%\MeetingCopilotWhisper\app`) runs an installed copy. It has to be updated with the repo's usual build/deploy (`build-whisper-server.bat` / `deploy\`) before Pheme can use the new fields. Don't run the installer without asking.

---

## Part B: Pheme pure logic (`C:\claude\Artemis`, package `com.limelight.voicetyping`)

### Task 3: Keywords, hallucination filter, safety gates

**Files:**
- Create: `app/src/main/java/com/limelight/voicetyping/Keywords.java`, `HallucinationFilter.java`, `TranscriptionResult.java`, `SafetyGates.java`
- Test: `app/src/test/java/com/limelight/voicetyping/KeywordsTest.java`, `HallucinationFilterTest.java`, `SafetyGatesTest.java`

**Interfaces:**
- Produces:
  - `enum Keywords.Command { OPEN_IT, OPEN_EN, SEND, CANCEL, UNDO, NONE }`
  - `static String Keywords.normalize(String text)`: lower-case (Locale.ROOT), strip punctuation (`\p{P}`), collapse whitespace, trim.
  - `static Keywords.Command Keywords.classify(String text)`: exact match on the normalized whole text.
  - `static boolean HallucinationFilter.isHallucination(String text)`
  - `final class TranscriptionResult { final String text; final String language; final Float noSpeechProb; final Float avgLogprob; final Float compressionRatio; boolean hasConfidence(); }`. Fields are null for an old server.
  - `SafetyGates` constants `MIN_COMMAND_SPEECH_MS = 250`, `MAX_COMMAND_SPEECH_MS = 1500`, `MAX_NO_SPEECH_PROB = 0.5f`, `MIN_AVG_LOGPROB = -0.8f`, `MAX_COMPRESSION_RATIO = 2.4f`, `MIN_COMMAND_RMS = 600` (starting value, tuned in Task 10).
  - `static boolean passesConfidence(TranscriptionResult r)`: true when `!r.hasConfidence()`.
  - `static boolean isCommandShaped(int speechMs, double rms)`.

- [ ] **Step 1: Write failing tests.**
  - `KeywordsTest`:
    - `classify("Invia.") == SEND`, `classify("  SEND! ") == SEND`, `classify("scrivi") == OPEN_IT`, `classify("Write") == OPEN_EN`
    - `classify("annulla") == CANCEL`, `classify("Cancel.") == CANCEL`, `classify("cancella ultima") == UNDO`, `classify("Undo") == UNDO`
    - `classify("gli ho detto di inviare la mail") == NONE`, `classify("invia il messaggio") == NONE`, `classify("scrivi ciao a tutti") == NONE`, `classify("") == NONE`, `classify(null) == NONE`
  - `HallucinationFilterTest`:
    - true for `"Grazie."`, `"grazie a tutti"`, `"Grazie per la visione!"`, `"Sottotitoli a cura di QTSS"`, `"Thank you."`, `"Thanks for watching!"`, `"you"`, `"Bye."`, `"..."`, `""`, `"   "`
    - false for `"grazie mille ragazzi, bel raid"` and `"thank you for the carry"`
  - `SafetyGatesTest`:
    - `passesConfidence` false when no_speech 0.6, true at 0.5
    - false when logprob −0.9, true at −0.8
    - false when compression 2.5
    - `missingConfidencePassesWhenServerIsOld`: all-null passes
    - `isCommandShaped(249, 1000) == false`, `(250, 1000) == true`, `(1500, 1000) == true`, `(1501, 1000) == false`, `(800, 599) == false`
- [ ] **Step 2: Run the tests.** Expected: FAIL (classes missing).
- [ ] **Step 3: Implement the four classes.** Keyword and hallucination lists are static sets of normalized strings. The hallucination check is an exact match on normalized text, plus "normalized text starts with `sottotitoli`" and "is empty after normalization".
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** "voice-typing: keywords, hallucination filter, safety gates".

### Task 4: Dictation state machine

**Files:**
- Create: `app/src/main/java/com/limelight/voicetyping/DictationMachine.java`, `OverlayState.java`
- Test: `app/src/test/java/com/limelight/voicetyping/DictationMachineTest.java`

**Interfaces:**
- Consumes: Task 3 (`Keywords`, `HallucinationFilter`, `SafetyGates`, `TranscriptionResult`).
- Produces:
  - `final class OverlayState { enum Mode { IDLE, OPEN, TRANSCRIBING, COUNTDOWN, SENT, CANCELLED, CANCELLED_SILENCE, NOTHING_TO_SEND, REPEAT_SEND, UNCLEAR } final Mode mode; final String language /* "it","en" or null */; final String text; final int countdownSeconds; }`
  - `interface DictationMachine.Output { void showOverlay(OverlayState s); void send(String text); }`. Both are called synchronously from the caller's thread.
  - `DictationMachine(Output out)` with constants `COUNTDOWN_MS = 2000`, `SILENCE_DISCARD_MS = 30_000`, `STALE_RESULT_MS = 10_000`, `IDLE_MAX_SPEECH_MS = 1500`.
  - `boolean shouldTranscribe(int speechMs)`: always true when a message is open (OPEN/COUNTDOWN); otherwise `speechMs <= IDLE_MAX_SPEECH_MS`.
  - `String forcedLanguage()`: null when idle, else `"it"` / `"en"`.
  - `void onSpeechStart(long nowMs, boolean loud)`: if COUNTDOWN and loud, stop the countdown and go back to OPEN.
  - `long onUtteranceQueued(long endedAtMs, int speechMs, double rms)`: returns a sequence id, assigned in increasing order.
  - `void onResult(long seqId, long nowMs, TranscriptionResult r)` and `void onFailure(long seqId, long nowMs)`. Results are buffered and applied strictly in seq order.
  - `void tick(long nowMs)`: drives the countdown seconds, the countdown expiry (calls `send`), and the 30 s silence discard (measured from the last utterance end or open).
  - `void reset()`: back to IDLE without sending, used for stream end and disable.

- [ ] **Step 1: Write failing tests**, with a recording `Output` and explicit `nowMs` values:
  - `openWithScriviSetsItalian`: an idle seq with "scrivi" (600 ms, rms 1000, confident) gives mode OPEN, language "it", `forcedLanguage() == "it"`.
  - `writeOpensEnglish`.
  - `dictationAppendsWithSpace`: after open, "ciao a tutti" then "come va" gives text "ciao a tutti come va".
  - `undoRemovesLastPhrase`.
  - `sendStartsCountdownThenSends`: "invia" gives COUNTDOWN with seconds 2. `tick(+1000)` gives seconds 1. `tick(+2000)` calls `send("ciao a tutti")` exactly once and shows SENT, then IDLE.
  - `speechDuringCountdownStopsSend`: during COUNTDOWN, `onSpeechStart(t, true)` goes back to OPEN. A later `tick` past 2 s doesn't send.
  - `quietSpeechDoesNotStopCountdown`: `onSpeechStart(t, false)` keeps the countdown.
  - `annullaDuringMessageDiscards` gives CANCELLED, and no send.
  - `sendKeywordAfterStoppedCountdownIsIgnoredUntilRepeated`: the speech-start stop is followed by an "invia" result **that was queued during the countdown**. It's ignored (stays OPEN). A new "invia" queued afterwards starts a fresh countdown.
  - `emptySendShowsNothingToSend`.
  - `untrustedSendShowsRepeat`: an "invia" with no_speech 0.7 gives REPEAT_SEND, stays OPEN, no countdown. "invia" at 1600 ms speech, or rms 300, gives the same.
  - `hallucinationIgnored`: "Grazie." while OPEN leaves text unchanged and shows UNCLEAR.
  - `lowConfidenceDictationShowsUnclear`.
  - `silenceDiscardsAfter30s`: OPEN with no utterances, then `tick(open+30_000)` gives CANCELLED_SILENCE, and no send.
  - `staleResultIsDroppedWithQuestionMark`: a result arriving 10_001 ms after its utterance ended is dropped, with UNCLEAR.
  - `resultsAppliedInUtteranceOrder`: queue seq1 "ciao" and seq2 "invia". Deliver seq2 first; nothing is applied yet. Then seq1 gives text "ciao" followed by COUNTDOWN.
  - `failureSkipsSeqWithoutBlocking`: `onFailure(seq1)` lets seq2 apply.
  - `resetDuringCountdownTypesNothing`.
  - `idleLongSpeechNotTranscribed`: `shouldTranscribe(1600) == false` when IDLE, true when OPEN.
  - `idleNonKeywordIgnoredSilently`: idle "ciao" shows nothing new and stays IDLE.
- [ ] **Step 2: Run the tests.** Expected: FAIL.
- [ ] **Step 3: Implement `DictationMachine`.** Not thread-safe by design: the engine (Task 9) calls it from one thread. A seq queued while COUNTDOWN is active, or before a speech-start stop, is tagged so that its send keyword is ignored. Phrases live in an `ArrayList<String>` (undo removes the last).
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** "voice-typing: dictation state machine".

### Task 5: Audio helpers, segmenter, Whisper client

**Files:**
- Create: `app/src/main/java/com/limelight/voicetyping/Downsampler.java`, `SpeechDetector.java`, `Segmenter.java`, `Utterance.java`, `Wav.java`, `WhisperClient.java`
- Modify: `app/build.gradle` (add `testImplementation 'com.squareup.okhttp3:mockwebserver:4.12.0'`)
- Test: `DownsamplerTest.java`, `SegmenterTest.java`, `WavTest.java`, `WhisperClientTest.java` in `app/src/test/java/com/limelight/voicetyping/`

**Interfaces:**
- Produces:
  - `final class Downsampler { short[] push(short[] in48k, int count) }`: stateful 48 kHz to 16 kHz conversion (3:1). Average each 3-sample group, carrying leftovers between calls.
  - `interface SpeechDetector { int FRAME = 512; float probability(short[] frame16k); void reset(); }`
  - `final class Utterance { final short[] pcm16k; final int speechMs; final double rms; final long endedAtMs; }`
  - `interface Segmenter.Listener { void onSpeechStart(long nowMs, double rms); void onUtterance(Utterance u); }`
  - `Segmenter(SpeechDetector d, Listener l)` with constants `START_PROB = 0.5f`, `END_PROB = 0.35f`, `PRE_ROLL_MS = 300`, `POST_PAD_MS = 250`, `END_SILENCE_MS = 700`, `MIN_UTTERANCE_MS = 250`, `MAX_UTTERANCE_MS = 20_000`, and method `void push(short[] pcm16k, int count, long nowMs)`. It frames into 512-sample frames (32 ms). `speechMs` counts frames from speech start to the last frame ≥ END_PROB. `rms` is over the speech frames.
  - `static byte[] Wav.encode(short[] pcm, int sampleRate)`: 44-byte header, mono, 16-bit, little-endian.
  - `WhisperClient(OkHttpClient http, String baseUrl, String token)` with:
    - `TranscriptionResult transcribe(short[] pcm16k, String languageOrNull, String prompt) throws IOException`: sends `file`, `prompt`, `temperature=0`, and `language` when non-null. Throws on a non-200 response.
    - `String health() throws IOException`: returns the `model`.
  - Prompt constants: `PROMPT_IT = "Chat di gioco World of Warcraft."` and `PROMPT_EN = "World of Warcraft game chat."`. When idle, use PROMPT_IT.

- [ ] **Step 1: Write failing tests.**
  - `DownsamplerTest`: 48 k input `{3,3,3,6,6,6}` gives `{3,6}`. A 4-sample push followed by a 2-sample push gives the same as one 6-sample push.
  - `WavTest`: 1600 samples give 3244 bytes, with "RIFF", "WAVE", rate 16000, 1 channel, 16 bits at the standard offsets.
  - `SegmenterTest`, with a fake detector returning a scripted probability per frame:
    - 10 silent frames, 20 speech frames (0.9), then 25 silent frames give one `onSpeechStart` at the first speech frame and one `Utterance` with `speechMs == 640` (20×32).
    - The pcm length covers pre-roll (300 ms, 9 frames) + speech + post-pad (250 ms, 8 frames), clipped to the available audio.
    - A dip to 0.4 (above END_PROB) doesn't end speech.
    - 6 speech frames (192 ms) give no utterance.
    - 21 s of continuous speech is force-cut at 20 s (MAX_UTTERANCE_MS), and segmenting continues afterwards.
    - Speech end needs 700 ms below END_PROB (22 frames).
  - `WhisperClientTest` (MockWebServer):
    - `sendsMultipartWithLanguagePromptTemperature`: the request has parts `file`, `language=it`, `prompt`, `temperature=0`, and headers `x-client-name: pheme-voice` and `Authorization: Bearer t`.
    - `noLanguageFieldWhenNull`.
    - `noAuthHeaderWhenTokenEmpty`.
    - `parsesConfidence`: the response `{"text":"ciao","language":"it","duration":1.0,"compute_s":0.5,"no_speech_prob":0.1,"avg_logprob":-0.3,"compression_ratio":1.2}` gives those values.
    - `oldServerResponseHasNullConfidence`.
    - `non200Throws`.
    - `healthReturnsModel`.
- [ ] **Step 2: Run the tests.** Expected: FAIL.
- [ ] **Step 3: Implement the classes.** `WhisperClient` uses OkHttp `MultipartBody` and Gson or `org.json` for parsing (both are available). Call timeout is 15 s.
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Commit.** "voice-typing: downsampler, segmenter, WAV, Whisper client".

---

## Part C: Pheme Android wiring

### Task 6: Silero VAD detector (and CPU measurement on the dongle)

**Files:**
- Modify: `app/build.gradle` (add `implementation 'com.microsoft.onnxruntime:onnxruntime-android:1.20.0'`)
- Create: `app/src/main/assets/voice_typing/silero_vad.onnx` (Silero VAD **v5**, from `snakers4/silero-vad` at a tagged release, `src/silero_vad/data/silero_vad.onnx`, MIT; note the tag and license in `app/src/main/assets/voice_typing/README.md`)
- Create: `app/src/main/java/com/limelight/voicetyping/SileroSpeechDetector.java`, `EnergySpeechDetector.java`
- Test: `EnergySpeechDetectorTest.java` (Silero is checked on the device only)

**Interfaces:**
- Consumes: `SpeechDetector` (Task 5).
- Produces:
  - `SileroSpeechDetector(Context c) implements SpeechDetector, Closeable`. The model takes `input` float[1][576] (64 samples of context from the previous frame + 512 new, scaled /32768f), `state` float[2][1][128] (carried between calls, zeroed by `reset()`), and `sr` long 16000. It outputs `output` [1][1] and `stateN`. Use 1 intra-op thread.
  - `EnergySpeechDetector implements SpeechDetector`: RMS-based, probability 0.9 above `rms 500`, 0.1 below 250, linear in between. It's the fallback if ONNX Runtime fails to load, and the detector in tests.
  - `static SpeechDetector SpeechDetectors.create(Context c)`: tries Silero, logs, and falls back to Energy.

- [ ] **Step 1: Write failing test.** `EnergySpeechDetectorTest`: a silent frame gives < 0.35, a frame of amplitude ±3000 gives > 0.5.
- [ ] **Step 2: Run, implement `EnergySpeechDetector` and `SpeechDetectors`, run.** Expected: PASS.
- [ ] **Step 3: Implement `SileroSpeechDetector`.** Add the dependency and the asset. `./gradlew.bat :app:assembleNonRoot_gameDebug` succeeds. Report the armeabi-v7a APK size change against the previous build (expected a few MB).
- [ ] **Step 4: Device check.** Install on the dongle (memory: armeabi-v7a APK, `com.limelight.noirdebug`, wireless adb via `adb mdns services`). Run a debug-only log of mean/max `probability()` time over 1000 frames during a stream. Silero at 32 ms frames must average **< 3 ms per frame** on the dongle; record the numbers in the commit message. If it's slower, use `EnergySpeechDetector` by default and say so to the user.
- [ ] **Step 5: Commit.** "voice-typing: Silero VAD detector with energy fallback".

### Task 7: Voice typing state, phone page switch and routes

**Files:**
- Create: `app/src/main/java/com/limelight/voicetyping/VoiceTypingState.java`
- Modify: `app/src/main/java/com/limelight/phonekeyboard/PhoneKeyboardApi.java` (status body plus a new route), `PhoneKeyboardService.java` (pass the state), `app/src/main/assets/phone_keyboard/index.html`
- Test: `app/src/test/java/com/limelight/voicetyping/VoiceTypingStateTest.java`, `app/src/test/java/com/limelight/phonekeyboard/PhoneKeyboardApiTest.java`, `PhoneKeyboardPageTest.java`

**Interfaces:**
- Produces:
  - `final class VoiceTypingState`: process-wide singleton `get(Context)`. The test constructor takes `(SharedPreferences prefs)`; prefs file `"voice_typing"`, key `"enabled"`, default false.
    - `boolean isEnabled()` and `void setEnabled(boolean)`, which persists and notifies listeners.
    - `enum Status { OFF, WAITING_FOR_STREAM, LISTENING, MESSAGE_OPEN, SERVER_PROBLEM, SERVER_TOO_OLD, NOT_CONFIGURED }`, with `Status status()` and `void setStatus(Status s, String detail)`.
    - `interface Listener { void onEnabledChanged(boolean on); }`, `addListener` and `removeListener` (listeners are called on the thread that changed it).
  - HTTP:
    - `GET /api/status` returns `{"state":"ready|waiting","voice":{"enabled":bool,"status":"<status lower-case>","detail":"…"}}`.
    - `POST /api/voice` with body `{"enabled":true|false}` returns 200 `{"ok":true,"enabled":bool}`. It works with or without a stream; it gives 400 on a bad body and 401 without a key.
  - `PhoneKeyboardApi` constructor gains a `VoiceTypingState voice` parameter (the last one).

- [ ] **Step 1: Write failing tests.**
  - `VoiceTypingStateTest`: enabled persists across a new instance on the same prefs, listeners are notified, and status defaults to OFF.
  - `PhoneKeyboardApiTest`:
    - update `statusReflectsStream` to the new body
    - `voiceToggleWorksWithoutStream`: a POST `{"enabled":true}` gives 200 and `state.isEnabled()`
    - `voiceToggleNeedsKey` gives 401
    - `voiceToggleBadBodyIs400` for `{}`, `{"enabled":"yes"}` and `{`
  - `PhoneKeyboardPageTest`: the page contains `/api/voice` and an element with id `voice`.
- [ ] **Step 2: Run the tests.** Expected: FAIL.
- [ ] **Step 3: Implement.**
  - State and API as above.
  - Page: a switch row **above the tabs** with label "Voice typing" and a status line, wired to `/api/voice` and read from each `/api/status` poll. Status text per status:
    - off: "Off"
    - waiting_for_stream: "On, waiting for a stream"
    - listening: "Listening: say “scrivi” or “write”"
    - message_open: "Taking a message…"
    - server_problem: "Can't reach the Whisper server" + detail
    - server_too_old: "Whisper server too old for safety checks"
    - not_configured: "Set the Whisper server in Pheme settings"
  - The switch's `mousedown` calls `preventDefault`, like the other buttons.
- [ ] **Step 4: Run** the `com.limelight.phonekeyboard.*` and `com.limelight.voicetyping.*` tests. Expected: PASS.
- [ ] **Step 5: Commit.** "voice-typing: persisted switch and phone page control".

### Task 8: Settings screen

**Files:**
- Modify: `app/src/main/res/xml/preferences.xml` (next to `phone_keyboard_paired_phones`, around line 257), `app/src/main/java/com/limelight/preferences/PreferenceConfiguration.java`, `StreamSettings.java`, `values/strings.xml`, `values-it/strings.xml`
- Test: `app/src/test/java/com/limelight/voicetyping/VoiceTypingConfigTest.java`

**Interfaces:**
- Produces:
  - pref keys `voice_typing_server_url` (EditText, default ""), `voice_typing_server_token` (EditText, password input, default ""), `voice_typing_enter_first` (CheckBox, default false), `voice_typing_test` (Preference, click runs a test)
  - `final class VoiceTypingConfig { final String serverUrl; final String token; final boolean enterFirst; static VoiceTypingConfig from(SharedPreferences defaultPrefs); boolean isConfigured(); }`. The URL is trimmed with the trailing "/" removed. `isConfigured()` is true when the URL starts with `http://` or `https://`.

- [ ] **Step 1: Write failing test.** `VoiceTypingConfigTest` covers trimming, the trailing slash, `isConfigured` for "", "192.168.1.5:8767" (false), and "http://192.168.1.5:8767/" (true, normalized).
- [ ] **Step 2: Run, implement, run.** Expected: PASS.
- [ ] **Step 3: Wire the Test preference.** On click, run `WhisperClient.health()` off the main thread, then show a toast: "Connected: model large-v3" or "Can't reach the Whisper server: <reason>". Also make one tiny 0.3 s silent `transcribe` with `language="it"`. If the response has no confidence, the toast adds "(server too old for safety checks)".
- [ ] **Step 4: Build.** `./gradlew.bat :app:assembleNonRoot_gameDebug`. Expected: success.
- [ ] **Step 5: Commit.** "voice-typing: settings for server, token and Enter-first".

### Task 9: Capture tap, engine, overlay and Game wiring

**Files:**
- Modify: `app/src/main/java/com/limelight/binding/audio/MicrophoneCaptureManager.java` (add the tap)
- Create: `app/src/main/java/com/limelight/voicetyping/VoiceTypingEngine.java`, `VoiceTypingOverlay.java`
- Modify: `app/src/main/java/com/limelight/Game.java` (capture policy, engine lifecycle next to `phoneKeyboardSink` attach at ~3827 and detach at ~3524, overlay view), `app/src/main/res/layout/activity_game.xml` (overlay TextView), strings
- Test: `app/src/test/java/com/limelight/voicetyping/VoiceTypingEngineTest.java`, `app/src/test/java/com/limelight/binding/audio/MicrophoneCaptureManagerTest.java` (extend if it exists, else create)

**Interfaces:**
- Consumes: Tasks 3–8.
- Produces:
  - `MicrophoneCaptureManager`:
    - `interface PcmTap { void onPcm(short[] buf, int count); }` and `void setPcmTap(PcmTap tap)` (volatile). The tap is called in `runCaptureLoop` right after `queueMicrophonePcm` (or where it would be when not streaming), on the capture thread. It must copy and return immediately.
    - `boolean isCapturing()` and `boolean isStreamingToHost()`.
  - `VoiceTypingEngine`:
    - `VoiceTypingEngine(SpeechDetector detector, Transcriber transcriber, Typist typist, VoiceTypingState state, DictationMachine.Output overlay, Clock clock)`
      - `interface Transcriber { TranscriptionResult transcribe(short[] pcm16k, String lang, String prompt) throws IOException; }` (WhisperClient adapts to it)
      - `interface Typist { boolean type(List<TypingAction> actions); }` (backed by `PhoneKeyboardHub.get()::type`)
      - `com.limelight.phonekeyboard.Clock` for time
    - Methods: `PcmTap tap()`, `start()`, `stop()` (stops and resets the machine; nothing is typed), `void setEnterFirst(boolean)`.
    - It owns one worker thread that handles: a bounded queue of PCM chunks (capacity 50 × 40 ms; drop the oldest when full), Downsampler → Segmenter → DictationMachine, and a 100 ms `tick`.
    - It owns one transcription thread with a bounded queue of 4 utterances (when full, the newest gets `onFailure`). Results are posted back to the worker thread.
    - `Segmenter.Listener.onSpeechStart(nowMs, rms)` maps to `machine.onSpeechStart(nowMs, rms >= SafetyGates.MIN_COMMAND_RMS)`. That is the "loud speech start" that stops a countdown.
    - `send(text)` builds the action list: `[ENTER key if enterFirst] + TextSplitter.split(text) + [ENTER key]`, and passes it as one `typist.type(...)` call.
    - Status: LISTENING / MESSAGE_OPEN follow the machine. A transcription IOException sets SERVER_PROBLEM with the reason, retries the next utterance normally, and backs off from 1 s to 30 s (max) before sending again while failures continue. A result without confidence sets SERVER_TOO_OLD (it still works).
  - `VoiceTypingOverlay(TextView view)` implements `DictationMachine.Output.showOverlay`, posted to the main thread:
    - IDLE: "🎙"
    - OPEN / TRANSCRIBING: "🎙 IT · <text>…", showing the tail when longer than 3 lines
    - COUNTDOWN: "Invio tra 2…" / "Sending in 2…"
    - transient modes (SENT "Inviato ✓", CANCELLED "Annullato", CANCELLED_SILENCE "Annullato (silenzio)", NOTHING_TO_SEND "Niente da inviare", REPEAT_SEND "Ripeti “invia”", UNCLEAR "?"): shown for 1.5 s.
    - Strings follow the message language; IDLE follows the app locale. The view is gone while voice typing is disabled. It's non-focusable and non-clickable.
  - Game capture policy, as `void updateMicrophoneCapture()` called at stream start, on `VoiceTypingState` changes, and at stream end:
    - mic streaming enabled and negotiated: `startStreaming`
    - otherwise, voice typing enabled and configured: `startPreview` (local only)
    - otherwise: stop
    - The engine starts when enabled, configured and the stream is up, and stops otherwise. Status is set to WAITING_FOR_STREAM when the stream ends while enabled, and to NOT_CONFIGURED when enabled but not configured.

- [ ] **Step 1: Write failing tests.**
  - `VoiceTypingEngineTest`, with `EnergySpeechDetector`, a fake `Transcriber` scripted by call order, a recording `Typist`, a fake clock, and a synchronous test hook `engine.drainForTest()` that processes queues on the calling thread:
    - `fullFlowSendsMessage`: push synthetic loud/silent PCM for the utterances "scrivi", "ciao a tutti", "invia" (scripted results), advance the clock 2 s, and drain. The typist got exactly one call, equal to `TextSplitter.split("ciao a tutti") + [ENTER]`.
    - `sendTypesEnterTextEnterInOneTask`: with enterFirst on and text "è già finito, andiamo!", the actions are `[ENTER] + split(text) + [ENTER]` in one call.
    - `disableMidCountdownTypesNothing`: `stop()` during the countdown means no typist calls.
    - `serverErrorShowsProblemAndKeepsListening`: the first transcribe throws, giving status SERVER_PROBLEM. A later utterance after the backoff is transcribed.
    - `oldServerSetsTooOld`.
    - `idleLongSpeechNeverSentToServer`: a 3 s loud utterance while idle gives zero transcriber calls.
  - `MicrophoneCaptureManagerTest.tapReceivesPcmWhenNotStreaming`: with a fake `PcmSource` (the package-private constructor taking a provider already exists), `startPreview` plus a tap means the tap gets the buffers.
- [ ] **Step 2: Run the tests.** Expected: FAIL.
- [ ] **Step 3: Implement the tap, engine and overlay.** The tap is optional: when null, the capture loop is unchanged.
- [ ] **Step 4: Run the tests.** Expected: PASS.
- [ ] **Step 5: Wire Game.** Overlay TextView top-right in `activity_game.xml`: small text, semi-transparent dark background, not focusable. Add the engine lifecycle and `updateMicrophoneCapture()` as specified. Use the existing RECORD_AUDIO checks; if permission is missing, set `SERVER_PROBLEM` with detail "microphone permission".
- [ ] **Step 6: Run the full suite and build.** `./gradlew.bat :app:testNonRoot_gameDebugUnitTest` then `:app:assembleNonRoot_gameDebug`. Expected: both pass.
- [ ] **Step 7: Commit.** "voice-typing: capture tap, engine, overlay and stream wiring".

### Task 10: On-device validation, tuning and docs

**Files:**
- Modify: tunable constants in `SafetyGates.java`, `Segmenter.java` (only if the measurements call for it), `CHANGELOG.md` (Unreleased → Added), `README.md` (feature line)
- Create: `docs/investigations/2026-11-xx-voice-typing-validation.md` with the measurements

**Interfaces:** none new.

- [ ] **Step 1: Deploy.** Make sure the user has updated the installed Whisper server (Task 2, Step 6). Install the APK on the dongle.
- [ ] **Step 2: Run a scripted session with the user.** In a WoW stream with the G435:
  - 10× "scrivi" → sentence → "invia"
  - 5× "write" → English sentence → "send"
  - 5× "annulla" mid-message
  - 5× speech during the countdown
  - 5 minutes of normal talking while idle
  - 2 minutes of loud game audio with no speech
  Record: false opens, false sends (**must be 0**), missed keywords, phrase latency, the RMS of commands vs bleed.
- [ ] **Step 3: Check the GPU.** With the AMD overlay or PresentMon, compare frame times with and without dictation bursts. If there are visible spikes, report them to the user with the spec's options (large-v3-turbo instance, CPU small/medium). Don't switch without asking.
- [ ] **Step 4: Check the dongle.** Measure CPU and stream video drops with voice typing idle and dictating, compared with off (stats overlay "frames dropped by network" and `/proc/net/udp` drops, see `docs/investigations/2026-11-08-fec-lag.md`).
- [ ] **Step 5: Tune.** Adjust `MIN_COMMAND_RMS` and the VAD thresholds from the measurements, re-run the unit tests, and write the investigation doc.
- [ ] **Step 6: Update docs.** CHANGELOG entry under Unreleased → Added ("Voice typing"); README feature line.
- [ ] **Step 7: Commit.** "voice-typing: device tuning, validation notes and docs".
