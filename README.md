<p align="center">
  <img src="fastlane/metadata/android/en-US/images/featureGraphic.png" width="640" alt="opossum.play">
</p>

# Opossum Play for Android

Play your PC's games on your TV, phone or tablet. The PC runs the game; Opossum Play shows the picture, plays
the sound, and sends back your controller, mouse, keyboard and voice.

It is made for the TV first: everything works with the remote's arrows, OK and Back. In English and Italian.

![The home screen on a TV: your PCs at the top, the selected PC's games below](docs/images/tv-home.png)

**Contents:** [What you need](#what-you-need) · [Install](#install) · [First game](#first-game) ·
[During a game](#during-a-game) · [What it adds](#what-it-adds) · [If something goes wrong](#if-something-goes-wrong) ·
[Where it comes from](#where-it-comes-from) · [Build it yourself](#build-it-yourself)

## What you need

- **A PC with streaming software.** One of these:

  | On the PC | Systems | Your microphone on the PC |
  |---|---|---|
  | [Apollo for opossum.play](https://github.com/vefilippo/Apollo/releases/latest) (recommended) | Windows 10 and 11 | Yes, encrypted. Needs Steam installed, for its microphone driver |
  | [Apollo](https://github.com/ClassicOldSong/Apollo) | Windows | No |
  | [Sunshine](https://github.com/SunshineStream/Sunshine) | Windows, Linux, macOS | No |

- **A device with Android 5.0 or later**: Android TV, Google TV, Fire TV, phone or tablet.
  Some newer Fire TV sticks run Vega OS instead of Fire OS and can't install it: the Stick 4K Select, the 2026 Stick HD and
  the third-generation Stick 4K. *Settings → My Fire TV → About* on the stick shows which one it has.
- **A good network.** Connect the PC to the router by cable if you can, and use 5 GHz Wi-Fi for the device.

## Install

1. Open [Releases](https://github.com/vefilippo/pheme-android/releases) and choose the file for your device:

   | Device | File |
   |---|---|
   | Phones and tablets | `OpossumPlay-vX.Y.Z-arm64-v8a.apk` |
   | Chromecast with Google TV, most Fire TV devices and other 32-bit TV devices | `OpossumPlay-vX.Y.Z-armeabi-v7a.apk` |

   If your device refuses one file, try the other.
2. Install it:
   - **Phone or tablet:** open the file, and allow the installation when Android asks.
   - **TV:** allow apps from unknown sources in the TV's settings. Then type the file's address in an app such as
     Downloader, or install it from a computer with `adb install -r <file>`.

**Coming from Pheme?** Opossum Play is its new name, from version 2.0.0. Install it over Pheme: your PCs, pairings,
settings, profiles and paired phones stay. Don't uninstall Pheme first, because that deletes them.

## First game

1. **Open Opossum Play.** PCs on your network appear by themselves. If yours doesn't, choose *Add a console* (the app
   calls your PCs consoles) and type its address.
2. **Pair it, once.** Select the PC and a PIN appears. On the PC, open `https://localhost:47990`, the page of Apollo or
   Sunshine. If the browser warns about its certificate, go on anyway: the page is on your own PC. Sign in with the name and
   password you chose when you set it up, open *PIN* and type the PIN there.
3. **Choose a game.** *Desktop* shows the PC's whole screen.

Hold OK on a PC or a game, or press the remote's Menu button, to see what else you can do with it: wake the PC when it's off,
hide a game, or start it on a virtual display (with Apollo).

## During a game

Open the menu over the game with:

| You have | Do this |
|---|---|
| A remote, or a phone | Press or swipe Back (*Settings → App → Back opens the menu* turns this off) |
| A controller | Press Start twice quickly, hold the second press for a second, then let go |

![The menu over a game, with More open](docs/images/tv-menu.png)

- **Fix picture** asks the PC for a new picture, if it's stuck.
- **Stats** shows frame rate, delay and other numbers.
- **Phone** turns your phone into the keyboard.
- **Leave** closes the stream and keeps the game open on the PC, so you can come back to it.
- **More** has the clipboard, keys to send, mouse modes and PC commands. *Quit game* is here too: it closes the game on the PC.

With a USB headset plugged in, **Sound** moves the sound between the TV and the headset. While it is on the TV, the
headset's microphone is off.

These work without opening the menu:

| Do this | What happens |
|---|---|
| Hold Start on the controller for a second, then let go | Switches between controller and mouse |
| Start + Select + L1 + R1 | Leaves the stream |
| Ctrl + Alt + Shift + Q | Leaves the stream |
| Ctrl + Alt + Shift + Z | Gives the mouse and keyboard to the PC, or takes them back |
| Ctrl + Alt + Shift + C | Shows or hides the mouse pointer |

## What it adds

These are the things you won't find in Artemis or Moonlight for Android:

- **Your microphone on the PC**, for voice chat and calls. Turn it on in *Settings → Sound and microphone*, where you can
  test it too. Apollo for opossum.play receives it encrypted. A PC that takes no microphone gets nothing. Other software that takes one
  may receive it unencrypted.
- **USB headsets on devices that can't use them**, such as the Chromecast with Google TV: game sound, microphone, volume and
  the volume wheel.
- **Your phone as a keyboard and touchpad.** Choose *Phone* in the menu and scan the QR code with your phone. There is no app to
  install: save the page and open it again whenever you play. Phone and TV must be on the same network.
- **Voice typing in the game's chat.** Say "write", dictate, then say "send". In Italian: "scrivi" and "invia". Turn it on
  from the phone keyboard page. It listens through the microphone of the device you play on, or its USB headset, and needs your
  own Whisper server, usually on the PC
  ([what it must support](#whisper-server)).
- **A picture that repairs itself** when the Chromecast with Google TV gets stuck on green blocks. Leaving a game no longer
  risks restarting that device ([details](docs/investigations/2026-12-20-chromecast-green-and-reboots.md)).
- **A home screen, settings and menu made for the sofa**, with readable text and an amber outline that always shows where you are.

![Settings on a TV: groups on the left, their settings on the right](docs/images/tv-settings.png)

**From Artemis and Moonlight** it keeps HDR, H.264, HEVC and AV1 video, surround sound, custom resolutions and bitrates,
settings profiles, on-screen gamepad and keys, several mouse and touch modes, controller vibration and motion sensors, and
picture-in-picture. With Apollo on the PC it also keeps clipboard sync, virtual displays, PC commands and pairing with a one-time password.

What changed in each version: [CHANGELOG.md](CHANGELOG.md). Ideas for later: [TODO.md](TODO.md).

## If something goes wrong

| Problem | Try this |
|---|---|
| The PC doesn't appear | Check that it's on, that Apollo or Sunshine is running, and that both are on the same network. Then add it by address |
| The picture stutters or freezes | In *Settings → Picture*, lower the bitrate first, then the resolution |
| The picture is stuck or green | Choose *Fix picture* in the menu |
| The PC doesn't hear you | Install Apollo for opossum.play and Steam on the PC. In the game or voice app there, choose *Microphone (Steam Streaming Microphone)*. With a USB headset, set *Sound* to the headset. *Settings → Sound and microphone* tests the microphone itself |
| A second device can't start games, or its controller or mouse does nothing | Apollo gives full rights only to the first device you pair. On its *PIN* page, allow the others to launch apps and use input |
| The phone types nothing | On Apollo's page, allow keyboard input for this device |
| The saved phone page stopped working | The TV's address changed. Scan the QR code again, or give the TV a fixed address in your router |

**Away from home**, the PC must be reachable from outside. A VPN between the two is the safest way. Never open port 47990,
Apollo's and Sunshine's settings page, to the internet. *Test the network* in the PC's menu tells you whether the network
you are on blocks the ports for this. It doesn't test the PC.

### Whisper server

Voice typing works with a server that offers `/v1/audio/transcriptions` in OpenAI's style and answers
`/health` with JSON such as `{"status": "ok", "model": "<name>"}`.
The app looks for it on the PC you play from, on ports 8765 to 8784. For another address, or a token, use
*Settings → Voice and phone*. You can test it there too.

## Where it comes from

Opossum Play is a fork of [Artemis](https://github.com/ClassicOldSong/moonlight-android) by
[ClassicOldSong](https://github.com/ClassicOldSong), who also makes Apollo. Artemis is a fork of
[Moonlight for Android](https://github.com/moonlight-stream/moonlight-android), started by
[Cameron Gutman](https://github.com/cgutman), [Diego Waxemberg](https://github.com/dwaxemberg),
Aaron Neyer and [Andrew Hennessy](https://github.com/yetanothername) at Case Western Reserve University.
Most of what the app does is their work: thank you.

The streaming library is [vefilippo/moonlight-common-c](https://github.com/vefilippo/moonlight-common-c), a fork of
Moonlight's. Microphone streaming, there and in the app, started from the work of [logabell](https://github.com/logabell). This
project added its encryption, USB headsets, the phone keyboard and voice typing.

Opossum Play is independent: the projects above don't support it, so please don't send them its problems.
For Windows and Mac there is [Opossum Play for desktop](https://github.com/vefilippo/opossum-play-desktop).

Licence: GNU General Public License, version 3. See [LICENSE.txt](LICENSE.txt).

## Build it yourself

You need JDK 17, the Android SDK and NDK 27.0.12077973.

```bash
git clone --recursive https://github.com/vefilippo/pheme-android.git
cd pheme-android
./gradlew :app:assembleNonRoot_gameDebug
```

- If Gradle can't find the SDK, create a file called `local.properties` with a `sdk.dir=` line that points to it.
- The files are in `app/build/outputs/apk/nonRoot_game/debug`. This build type is the published app: it is called "debug" but
  isn't debuggable.
- Your build is signed with your own key, so it can't be installed over the published app.
- Run the tests with `./gradlew :app:testNonRoot_gameDebugUnitTest`.
- The icons, the TV banner and the store pictures are made from the SVGs in `scripts/brand/svg` with
  `python scripts/brand/make_brand.py`.

### Making a release

Versions follow semantic versioning (`VERSION`, tags `vX.Y.Z`).

1. In `CHANGELOG.md` move `## Unreleased` to `## X.Y.Z — YYYY-MM-DD` and raise its "Next version" line.
2. Set `VERSION`, and `versionName` and `versionCode` (+1) in `app/build.gradle`.
3. Run the tests.
4. Commit `release: vX.Y.Z` and tag it with `git tag -a vX.Y.Z`. Push the branch, then the tag by name
   (`git push origin vX.Y.Z`). Don't use `--follow-tags`: it also pushes the tags of the projects this one comes from.
5. Build at the tag. Rename the arm64-v8a file to `OpossumPlay-vX.Y.Z-arm64-v8a.apk` and the armeabi-v7a one to
   `OpossumPlay-vX.Y.Z-armeabi-v7a.apk`, and attach both to the GitHub release.
