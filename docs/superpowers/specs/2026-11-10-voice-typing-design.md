# Voice typing for Pheme: design

Date: 2026-11-10. Status: approved.

## Intent

While streaming a game to the TV (Chromecast with Google TV) with only a gamepad, the user
often needs to write a line of game chat, World of Warcraft being the main case. They can open
the chat box with the gamepad, but writing means picking up the phone (the phone keyboard
page, see `2026-11-08-phone-keyboard-design.md`) or a real keyboard.

The fix: **voice typing, controlled by spoken keywords**. The user switches it on from the
phone keyboard page. From then on Pheme listens to the headset microphone in the background.
Saying "scrivi" opens a message, the user dictates it, and saying "invia" types it into the PC
and sends it. A small overlay on the TV shows what was understood before it is sent.

Speech-to-text runs on the user's own **Whisper server** (MeetingCopilotWhisper, faster-whisper
`large-v3` on the gaming PC's RX 9070 XT), not Windows voice typing and not Android's
recognizer.

## Goals

- Dictate a chat message hands-free: "scrivi" → speak → "invia". The text lands in whatever
  has focus on the PC, followed by Enter.
- **Italian and English.** The start word picks the language: "scrivi" = Italian,
  "write" = English. The whole message is transcribed in that language.
- **See it before it's sent:** a small TV overlay shows the message as it builds up.
- **Turned on and off from the phone keyboard page** with one switch. It stays on, across streams
  and restarts, until the user switches it off there.
- Works **whether or not "stream microphone" is on**. With mic streaming off, the voice goes
  only to the Whisper server, so Discord and other PC apps don't hear the dictation.
- Uses the existing Whisper server, with only small, backward-compatible additions to it.

## Non-goals

- Word-by-word live captions. Text appears **phrase by phrase**, about a second after each
  pause. Streaming re-transcription would multiply GPU work on a GPU that is shared with the
  game.
- Voice commands beyond the message keywords (no "press F", no menu control).
- Editing by voice beyond "undo the last phrase" (no "replace X with Y").
- A dedicated on-device keyword-spotting engine (Vosk, Sherpa-ONNX KWS…) in v1. It could become
  a second, independent check on "invia" later if false sends happen in practice.
- Using the phone's microphone. Browsers only allow microphone access on https pages, and the
  phone page is plain HTTP.
- Running Whisper on the Chromecast.
- Changing the Whisper server's model. That would also change it for Meeting Copilot.

## Anti-goals (it fails even if it technically works)

- **It sends something the user didn't mean to send.** This is the user's top concern and
  overrides convenience everywhere below.
- It types into the PC before the user says "invia" (stray letters in WoW trigger key bindings).
- Silence, noise or game audio bleeding into the mic produces text or a command.
- It makes the game stutter or adds lag to the stream.
- It listens without the user being able to tell, or keeps listening after they think it's off.
- Audio leaves the user's own network, or recordings are kept.

## User experience

### Turning it on and off

- The phone keyboard page gets a **"Voice typing" switch**, shown on both tabs (Keyboard and
  Touchpad). Its state comes from Pheme, so it is correct when the page is reopened.
- **It stays on until the user switches it off on the page** (user's decision). There is no
  automatic switch-off: not at stream end, not after a period without use. The setting is saved
  and survives stream ends, app restarts and TV reboots. Pheme only actually listens **while a
  stream is running**. Between streams the switch keeps its state, and listening resumes
  automatically when the next stream starts. (The research recommended an auto-off for
  always-listening modes. The user chose otherwise; the always-visible overlay badge covers "it
  listens without the user being able to tell".)
- The switch can be changed any time the page is open, with or without a stream. The page shows
  "On, waiting for a stream" between streams.
- If the Whisper server isn't configured or can't be reached, switching on still saves the
  setting, but the page and the overlay show a clear problem ("Can't reach the Whisper server at
  …"). Pheme keeps retrying while a stream runs (with backoff), so it starts working once the
  server is up.

### Keywords

| Meaning | Italian | English |
|---|---|---|
| Open a message (sets the language) | scrivi | write |
| Send | invia | send |
| Discard | annulla | cancel |
| Remove the last phrase | cancella ultima | undo |

- Send, discard and undo are recognised in **both languages** whatever the message language.
- A keyword counts **only when it is the whole phrase**: said on its own, with a pause before
  and after. "Gli ho detto di inviare la mail" is dictation, not a send. "Scrivi ciao a tutti"
  does not open a message (my call: the start word must be alone too).
- Matching ignores case and punctuation. Beyond that it must be exact. Allowing a tiny edit
  distance (e.g. "invia." vs "invia", "Send!" vs "send") is left to the builder, but nothing
  looser.

### Dictating a message

1. Voice typing is on. The overlay shows a small idle indicator (🎙 off/on state) so the user
   always knows it's listening.
2. The user opens the chat box in the game with the gamepad, then says **"scrivi"**. The overlay
   opens: 🎙 · IT · "…".
3. The user speaks in phrases. After each pause the phrase is transcribed and appended. The
   overlay shows the full message so far, plus a "…" while a phrase is being transcribed.
4. **"cancella ultima" / "undo"** removes the last phrase.
5. **"invia" / "send"** starts a **2-second countdown** in the overlay ("Invio tra 2…"). The
   countdown is a cheap undo window aimed at the top anti-goal (my call, from the research).
   Transcribing a spoken "annulla" takes about 2 s, too slow to beat the countdown, so the rule
   is based on the on-device VAD instead (user's decision): **if speech starts during the
   countdown, the send is stopped immediately** and the message goes back to dictation. When
   that speech has been transcribed: "annulla"/"cancel" discards the message, a send keyword is
   ignored (the user says "invia" again after the pause), and anything else is appended as
   dictation. Speech that fails the gates or the hallucination filter is dropped, and the message
   stays open. The send is stopped by any of these (refined during implementation, in favour of
   the top anti-goal): any frame of the speech reaching the loudness minimum from "Keeping sends
   safe" (not only its first frame); **any utterance that completes** during the countdown, or
   between "invia" and its result, however quiet; and lost audio (capture chunks dropped under CPU
   load). Quiet noise too short to form an utterance (< 250 ms) doesn't stop it. Known cost,
   accepted: noise can stop a send, and the user repeats "invia". When the countdown ends with no
   speech, Pheme types the message:
   - optionally **Enter first** (setting "Press Enter before typing", default off), to open the
     chat box in games like WoW,
   - then the text,
   - then **Enter**.
   The overlay briefly shows "Inviato ✓" and closes.
6. **"annulla" / "cancel"** at any time discards the message. The overlay briefly shows
   "Annullato" and closes.
7. **30 seconds of silence** with a message open discards it. It's never sent. The overlay says
   "Annullato (silenzio)".
8. "invia" with an **empty message** does nothing except a short "Niente da inviare".
9. A send keyword that isn't trusted (fails the checks in "Keeping sends safe") **does not send**.
   The overlay shows "Ripeti 'invia'" and the message stays open.

Overlay text follows the message language (Italian strings for "scrivi", English for "write").
The idle indicator uses the app language.

### The overlay

- A small box in a corner of the stream (top-right by default, like other compact overlays),
  semi-transparent, never covering the centre of the screen. Visible only while voice typing is
  on.
- Idle: a small 🎙 badge. Message open: the badge plus language plus the text so far, wrapped to
  a few lines, showing the end when the text is long.
- **Position** (added 2026-11-12, user's request): any of the four corners. Set in Settings ("Mic
  badge position") or during a stream from the in-stream menu: "Move mic badge (now …)" moves it
  one corner on, clockwise, and saves the choice. The menu item shows only while voice typing is
  on.
- **Idle badge can be hidden** (added 2026-11-12, user's choice, off by default): "Mic badge only
  while speaking" hides the plain idle badge. The words, the countdown, notices and problem lines
  still show. With it on, the TV no longer shows that Pheme is listening while idle; the phone
  page still does.
- It must not steal focus or gamepad input from the stream.

### Settings (Pheme settings, under the existing phone keyboard / microphone area)

- **No address needed by default** (user's decision, added after approval): the Whisper server
  is assumed to run on the PC being streamed (the Apollo host). Pheme probes `/health` on that
  host's ports 8765–8784, because the server takes the first free port from 8765. It accepts the
  first JSON answer with `"status":"ok"` and a `"model"`, caches the port, and re-discovers when
  the cached port stops answering.
- **Whisper server address** (Advanced, empty by default): an explicit override, e.g.
  `http://192.168.178.x:8767`, used as is with no discovery.
- **Whisper server token**, optional, sent as `Authorization: Bearer …`.
- **Press Enter before typing**, default off.
- A **"Test"** action: with an override it checks that address. Otherwise it runs discovery on
  the last streamed PC and shows "Found Whisper server at host:port (model)" or "not found".

## How it works

### Audio

- Source: the same capture that feeds "stream microphone":
  `MicrophoneCaptureManager.runCaptureLoop`, 48 kHz mono 16-bit, 40 ms buffers, USB headset
  driver or Android `AudioRecord`. Voice typing gets a copy of each buffer next to the
  `MoonBridge.queueMicrophonePcm` call. It must never block or slow the capture thread: copy into
  a bounded queue and process elsewhere. Drop audio rather than delay the stream mic.
- **Mic streaming off:** when voice typing is on but "stream microphone" is off or the host
  didn't negotiate a microphone, Pheme still runs the capture loop **without** sending to the host
  (the capture manager already has a non-streaming mode, used by the settings preview). Switching
  voice typing off stops that capture. When mic streaming is on, nothing changes for the host.
- Downsample 48 kHz → 16 kHz for VAD and for the server.

### Cutting speech into phrases (on the Chromecast)

- A voice activity detector cuts the audio into utterances. Research recommends **Silero VAD**
  (MIT license, ONNX, 512-sample frames at 16 kHz). Lighter alternatives are acceptable if it's
  too heavy for the dongle (see "Left to the builder").
- Starting values from the research, to be tuned on the device:
  - speech starts at probability 0.5 and ends below 0.35 (hysteresis)
  - about 300 ms of audio kept before speech starts (ring buffer), 200–300 ms after
  - an utterance ends after **700 ms of silence** (this is also the "pause" that isolates keywords)
  - utterances under 250 ms are dropped
  - utterances are force-cut at 20 s
- An energy gate in front of the VAD is fine, so the model sleeps during silence.

### What gets sent to the server

- **Idle (voice typing on, no message open):** only short utterances (≤ 1.5 s of speech) are
  sent, because only those can be "scrivi"/"write". Longer speech is ignored on the device and
  never leaves it. This limits GPU load and privacy exposure while the user talks normally. The
  language is not known yet: the server's own Italian/English detection is used.
- **Message open:** every utterance is sent, with the message language forced.
- One request at a time, in order. If a phrase is still being transcribed when the next one ends,
  queue it (bounded). Results are applied in utterance order.
- Format: 16 kHz mono 16-bit WAV, `POST /v1/audio/transcriptions` (multipart, field `file`), with
  the token if set, and a client name header (e.g. `x-client-name: pheme-voice`) so requests are
  recognisable in the server's panel.

### Whisper server changes (MeetingCopilotWhisper, repo `C:\claude\meetingCoPilot`)

**One shared instance** (user's decision): voice typing uses the same server Meeting Copilot uses
(currently on port 8767). Meeting Copilot's "final pass" jobs hold the engine lock for seconds at
a time, but the user confirmed meetings and gaming never overlap, so no priority path or second
instance is needed. As a safety net, Pheme drops a phrase result that arrives more than 10 s after
the phrase ended (my call), and the overlay shows "?" so the user repeats it.

Today the endpoint ignores everything except `file`. It detects it/en itself, uses
`beam_size=1`, no VAD filter, and returns `{text, language, duration, compute_s}`. Voice typing
needs these **optional, backward-compatible** additions (Meeting Copilot keeps working
unchanged):

- `language` form field (`it` / `en`): when present, skip detection and force it.
- `prompt` form field: passed as `initial_prompt`. Pheme sends a short neutral context, e.g.
  "Chat di gioco World of Warcraft." / "World of Warcraft game chat." **Never the keywords**:
  that biases Whisper towards hallucinating them.
- `temperature=0` with no fallback when requested (form field `temperature`).
- The response also returns per-utterance confidence: the worst segment's `no_speech_prob`, the
  mean `avg_logprob`, and the max `compression_ratio` (or a `segments` list with those fields,
  OpenAI `verbose_json` style).

Pheme must cope with an older server that doesn't return confidence: then keywords are still
matched, but **sends require the countdown, and confidence-based rejection is skipped** (the
overlay can't do better). The "Test" action should say when the server is too old for the safety
checks.

### Keeping sends safe

"invia"/"send" triggers the countdown only if **all** of these hold:

1. A message is open and non-empty.
2. The whole utterance, normalised (case, punctuation, whitespace), equals a send keyword.
3. Its speech length is between 0.25 and 1.5 s.
4. It passes the confidence gates: `no_speech_prob ≤ 0.5`, `avg_logprob ≥ −0.8`,
   `compression_ratio ≤ 2.4` (starting values, tunable constants).
5. Its loudness (RMS) is above a minimum that close headset speech easily clears and game-audio
   bleed doesn't. Starting value tuned on the device.

The same isolation, length and confidence checks apply to "scrivi"/"write", "annulla"/"cancel" and
"undo". A failed check on "annulla" or "undo" just ignores the utterance. Ignoring a cancel is
safe, because nothing is sent without "invia" and the countdown.

**Hallucination filter:** any utterance (keyword or dictation) whose whole normalised text matches
a known Whisper hallucination is discarded. Starting list: "grazie", "grazie a tutti", "grazie per
la visione", anything starting with "sottotitoli", "thank you", "thanks for watching", "you",
"bye", "…", empty text. Kept as a small editable list in code. Dictation utterances failing the
confidence gates are also discarded, and the overlay shows a brief "?" so the user knows to repeat.

### Typing

- Uses the phone keyboard's typing path (`PhoneKeyboardHub` / `TextSplitter`): letters, digits and
  space as key presses, everything else (accents, punctuation) as Unicode text, order preserved.
  Enter as a key press. If the setting is on, Enter, then the text, then Enter, queued as one task
  so nothing interleaves with phone keyboard typing.
- Phrases are joined with a single space. Whisper's own capitalisation and punctuation are kept.
- If the stream ends during the countdown, nothing is typed.

### Phone page and app plumbing

- The page gets a voice typing switch and a status line (off / on / message open / server
  unreachable). It uses the existing paired-phone authentication and the same server.
- New routes, in the style of the existing ones: one to read the voice typing state (it can be
  part of `/api/status`), one to switch it on or off.
- Voice typing state lives in the app, owned by the active stream (like `PhoneKeyboardHub`'s
  sink). The Game activity shows the overlay and starts or stops the capture.

## Privacy

- Audio is processed only on the Chromecast and the user's own Whisper server on the LAN. Never a
  cloud service.
- Pheme doesn't store audio or transcripts, and never logs transcript text (same rule as the phone
  keyboard: lengths only).
- **Required server change (my call, settling the anti-goal):** today the server keeps every
  request's audio (`ctx.store.save`) and text (`ctx.tracker.seen`, shown in its panel). For
  requests with client name `pheme-voice` it must **not store the audio**, and the panel entry must
  **not contain the text**. It still shows the request with timings, lengths, language and
  confidence, so performance stays visible. Covered by server tests.
- While idle, only short utterances leave the device (see above).

## Constraints

- Pheme is an Android app (Java, `app/` module), forked from Artemis/Moonlight. Follow the existing
  code style.
- Target device: Chromecast with Google TV (Android 14, **armeabi-v7a**, weak quad-core Cortex-A55,
  2 GB RAM). Voice typing must not cause video drops or stutter in the stream. The dongle's receive
  thread is already CPU-sensitive (see `docs/investigations/2026-11-08-fec-lag.md`). VAD work must
  be bounded and measured. The APK grows with any native library: keep it reasonable (a few MB, not
  tens).
- Unit tests run with Robolectric (`./gradlew :app:testNonRoot_gameDebugUnitTest`) and are green.
  The keyword/state logic (message state machine, keyword matching, safety gates, hallucination
  filter, countdown) must be testable without a device or server.
- UI strings through Android string resources, English and Italian.
- The Whisper server is Python (FastAPI + faster-whisper) in `C:\claude\meetingCoPilot`. Its own
  tests must stay green.
- The GPU is shared with the game and the stream encoder. Transcription happens only in short bursts
  (one utterance at a time).

## Risks to check early

- **GPU impact on the game:** measure frame times in WoW with and without repeated transcriptions
  (AMD overlay or PresentMon). If spikes are noticeable, options in order: `large-v3-turbo` on a
  separate server instance just for voice typing, or a CPU `small`/`medium` int8 instance. Italian
  accuracy has to be checked before switching.
- **VAD cost on the dongle:** measure CPU while streaming with voice typing idle and during dictation.
- **Command reliability:** record a handful of "invia", "annulla", "scrivi", "write" and dictated
  sentences with the real headset, and check them against the gates before tuning thresholds.

## Left to the builder

- The VAD implementation (Silero via ONNX Runtime or Sherpa-ONNX, TEN VAD, WebRTC VAD + energy),
  provided it runs on armeabi-v7a within the CPU and APK-size constraints. Silero is preferred if it
  fits.
- Exact threshold values after measurement on the device (the numbers above are starting points).
- Overlay look and exact position, within "small, corner, semi-transparent, not stealing input".
- Exact page layout for the switch, and route names and payloads.
- HTTP client for the server calls (existing OkHttp if already in the app, else `HttpURLConnection`).
- How the server returns confidence (summary fields vs a `segments` list).
- Whether earcons in the headset (short beeps on open, send and cancel) are added. Nice to have,
  only if mixing a sound into the playback path is simple.
