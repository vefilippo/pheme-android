# Changelog

Opossum Play for Android, called Pheme up to version 1.2.1, is a fork of
[Artemis Android](https://github.com/ClassicOldSong/moonlight-android) with microphone streaming and a
USB headset driver. Older entries keep the name they were written with. Versions follow
[semantic versioning](https://semver.org/) and are tagged `vX.Y.Z`.

## Unreleased

Next version: 2.0.0

**Pheme is now Opossum Play**, with the same name and look as the browser and desktop versions. Install it over
Pheme: your PCs, pairings, settings, profiles and paired phones stay. After this version, going back to 1.2.1
means uninstalling, which deletes them.

### Added

- **One home screen for PCs and games.** Your PCs are cards at the top, with the selected one's games below. Each card says whether
  the PC is on, off, not paired or running a game. A running game comes first in the list.
- **New menu during a game.** One row at the bottom with sound, fix picture, statistics, phone and leave.
  Everything else is under *More*. The game stays visible behind it.
- **New settings.** Nine groups on the left, their settings on the right, with a line of help. The profile editor
  looks the same. Every setting of 1.2.1 is still there, with the value you chose.
- **New windows** for adding a PC, pairing, profiles, help, messages and questions. Text and buttons are readable
  from the sofa.
- **English and Italian texts**, written for this app. Before, less than half was in Italian. Many settings have a plainer
  name: "Stats", for example, was "Show performance stats while streaming".
- **New icon, TV banner and shortcut icons.** On Android 13 and later the icon can follow your phone's colours.

### Changed

- **Faster.** The app is no longer built as a test ("debug") version, so Android can prepare it in advance and its
  video and sound code is optimised. The app opens faster.
- **Everything works with only arrows, OK and Back.** An amber outline always shows where you are.
- "Quit game" is now under *More* in the menu, and asks first. *Leave* closes the stream and keeps the game open.
- On devices without a touchscreen, the menu no longer lists the touch controls.
- The other languages keep the translations that still fit. New and changed texts appear in English there.
- Download files are called `OpossumPlay-vX.Y.Z-arm64-v8a.apk` (phones and tablets) and
  `OpossumPlay-vX.Y.Z-armeabi-v7a.apk` (Chromecast with Google TV and other 32-bit TV devices).

### Fixed

- Starting another game could close the running one without asking, if the PC hadn't yet said what it was running.
- Pairing again after closing the PIN window showed no PIN.
- An old pairing attempt that ended late could undo a new one.
- Settings and the profile editor crashed if Android had closed the app in the background.
- With the app in a different language from the device, some texts changed language when the screen turned.
- A PC that didn't answer could hold up quitting a game.
- The five layouts of the virtual keys were all called "Profile 1".
- The session key could appear in an error message and in Android's log. It no longer does.
- "System equaliser" did nothing, and "Sound on the PC too" turned the sound effects on instead. Each now does only its
  own job.
- "Device vibration strength" had no effect with "Always vibrate this device" on.
- "Remember the mouse mode" could only be changed with "Mouse with controller" on.

## 1.2.1 — 2026-12-20

### Fixed

- **Chromecast with Google TV rebooting after a stream**: leaving a stream ran a misplaced decoder
  "watchdog" (inherited from upstream Artemis) that flushed the decoder just before closing it.
  On the dongle's Amlogic driver that could corrupt kernel memory and crash the device (kernel
  panic in `amvdec_ports`, seen as a freeze followed by a reboot). The watchdog is removed; it never
  ran during a stream, only at its end.
- **Green, frozen picture repairs itself**: when the decoder keeps receiving frames but outputs
  none for 500 ms (the Amlogic decoder stuck on a corrupted reference picture), Pheme asks the PC
  for a fresh IDR frame, as the "Refresh video" menu entry does. The menu entry stays.
- **Keyframe request storm (moonlight-common-c)**: while frames were being lost, Pheme asked the
  PC for a new keyframe on every lost frame (~20 per second). At high bitrates those keyframes
  overflow the Chromecast's receive buffer and get lost too, so the stream never recovered and
  the app could freeze until Android closed it ("app not responding"). Requests within 500 ms of
  the last one are now merged into one; the first still goes out at once.

### Changed

- **Version shown in the app**: Settings → Help → "Software Update" now reads "Pheme 1.x.y —
  based on Artemis by ClassicOldSong" and opens Pheme's GitHub releases instead of upstream
  Artemis's. Debug Info now lists the Pheme version and build number first.

### Removed

- **"Follow Update" (Obtainium)** in Settings → Help: it tracked upstream Artemis, so following
  it would have installed Artemis builds instead of Pheme.

## 1.2.0 — 2026-12-13

### Added

- **Right Alt as Command (Mac)** from upstream Artemis: an option that maps Right Alt to the
  Command key when streaming from a Mac, so Right Alt+C/V copy and paste. Off by default.

### Changed

- **Voice typing badge**: with the sound on the TV (headset mic off) the badge is now just the
  🎙 on red instead of a long warning line, and the badge sits closer to its screen corner.

## 1.1.0 — 2026-12-03

### Added

- **Phone keyboard** — type on the streamed PC from a phone's browser, no app to install. Pair
  once by scanning a QR code from the in-stream menu (Advanced Menu → "Phone keyboard"), then reopen the
  bookmarked page whenever a stream runs. Password mode, Enter, Backspace, Tab, Esc and the
  arrow keys are supported, plus shortcuts: sticky Win/Ctrl/Alt/Shift modifiers (arm one, then tap
  a key or type a letter, e.g. Win+X) and one-tap Start, Win+Tab, Win+D, Win+E, Alt+Tab, Alt+F4
  and Task Manager. A Touchpad tab moves the mouse: drag to move, tap to click, two-finger tap to
  right-click, two fingers to scroll, and hold-able Left/Middle/Right buttons for dragging.
  Manage or remove phones in *Settings → Paired phones*. Phone and
  TV must be on the same network.
- **Voice typing** — dictate a game chat message with the headset microphone, hands-free. Say
  "scrivi" (Italian) or "write" (English), speak the message, then "invia" to type it on the PC
  and press Enter, or "annulla" to drop it. A badge on the TV shows the words before they are
  sent. Saying "slash <word>" at the start gives "/<word>" for chat commands. Speech is
  transcribed by your own Whisper server on the streamed PC, found automatically. Switch it on
  or off from the phone keyboard page; it stays on until you switch it off. The badge can sit in
  any corner and can hide while idle (*Settings*, or step it round from the in-stream menu).
- **Game sound on the TV or the USB headset** — switch from the in-stream menu ("Sound: …") or
  with *Settings → Play sound on the TV instead of the USB headset*, also mid-stream. The headset
  microphone is off while the sound is on the TV.
- **Refresh video** in the in-stream menu asks the PC for a complete new picture. Use it when
  the picture is stuck with green blocks: on the Chromecast with Google TV the decoder can now
  and then reject every frame after one bad one, without any network loss, and only a new
  keyframe repairs it. Before, only a reconnect did.

### Fixed

- **Green blocks after packet loss on Chromecast with Google TV** — the Amlogic HEVC/AV1 decoder
  could keep showing corrupted green areas until a reconnect. Reference-frame invalidation is now
  off for Amlogic decoders detected through low-latency support, so the host sends a fresh
  keyframe instead.

## 1.0.0 — 2026-11-08

First release under the name **Pheme**, based on Artemis Android 20.2.6. It follows
`v20.2.6-mic.1` ("Artemis-mic").

### Added

- **USB headset driver in the app** for devices without kernel USB audio, such as the
  Chromecast with Google TV. It plays game audio and captures the headset microphone for
  streaming, on UAC1 and UAC2 headsets, through a native usbdevfs isochronous engine.
- Headset volume controlled through the headset's own feature unit (hardware volume, with a
  level-to-dB curve), with a fallback to software gain.
- Headset volume wheel support over HID, including on Android TV where the system doesn't
  pass the wheel through.
- Headset volume entry in the in-stream game menu.
- The headset microphone as a microphone source and picker entry. Switching between headset
  and Android audio happens live when the headset is plugged in or removed.
- Xbox-protocol controllers that Android exposes only as keyboard/mouse are claimed by the
  USB controller driver.

### Changed

- The app is renamed **Pheme**, with a refreshed icon: the Artemis wheel with radiating voice
  rings on deep violet. The adaptive icon is now a vector, and the Android TV banner is
  updated. Package IDs are unchanged, so existing installs and Apollo pairings carry over.
- Releases are versioned as Pheme `X.Y.Z` (`versionName` 1.0.0, `versionCode` 58).

### Fixed

- **Stream collapsing to ~0.5 FPS on weak devices.** Every recovered FEC block rebuilt the
  Reed-Solomon matrix with about 124 ms of wasted math on a Chromecast with Google TV. The
  video receive thread fell behind, its socket overflowed and the requested IDR frames were
  lost too. Matrix setup now takes 0.035 ms with a byte-identical result (moonlight-common-c
  `eecd540`). Write-up: [docs/investigations/2026-11-08-fec-lag.md](docs/investigations/2026-11-08-fec-lag.md).
- Four unit-test suites that had drifted from the app (profiles button type, layout
  inflation theme, application startup) pass again. The full suite is green (206 tests).

### Known limits

- Debug-signed builds (`com.limelight.noirdebug`), installed alongside official Artemis.
- On devices whose UDP receive buffer is capped at 256 KB (the Chromecast with Google TV),
  very large bursts can still cause a short hiccup that recovers on its own. A lower
  bitrate makes it rarer.
