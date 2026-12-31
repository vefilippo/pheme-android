# Opossum Play for Android

Play your PC's games on your TV, phone or tablet. Opossum Play streams the picture and sound from your
PC, and sends back your controller, mouse, keyboard and voice. It is made for the TV first:
everything works with the remote's arrows, OK and Back.

It was called **Pheme** up to version 1.2.1.

## What you need

- A PC with [Apollo](https://github.com/ClassicOldSong/Apollo) (Windows) or
  [Sunshine](https://github.com/LizardByte/Sunshine) (Windows, Linux or macOS).
- To use your microphone on the PC, install this version of Apollo:
  [vefilippo/Apollo v0.4.6-mic.1](https://github.com/vefilippo/Apollo/releases/tag/v0.4.6-mic.1) or later.
  The original Apollo can't receive a microphone.
- Android 5.0 or later, and a good network. Connect the PC by cable if you can.

## Install

1. Open [Releases](https://github.com/vefilippo/pheme-android/releases) and choose the file for your device:

   | Device | File |
   |---|---|
   | Phones and tablets | `OpossumPlay-vX.Y.Z-arm64-v8a.apk` |
   | Chromecast with Google TV, Fire TV and other 32-bit TV devices | `OpossumPlay-vX.Y.Z-armeabi-v7a.apk` |

   Versions up to 1.2.1 are named `Pheme-v…`.
2. On a phone, open the file and allow the installation when Android asks.
   On a TV, first allow apps from unknown sources in its settings. Then open the file's address with an app
   such as Downloader, or install it from a PC with `adb install -r <file>`.
3. Open Opossum Play. PCs on your network appear by themselves. Select yours and type the PIN on the PC.

**Coming from Pheme?** Install Opossum Play over it. Your PCs, pairings, settings, profiles and paired phones stay.
Don't uninstall Pheme first: that deletes them.

## What it adds

- **Your microphone on the PC.** Turn it on in *Settings → Sound and microphone*. The sound is encrypted only
  if the PC supports it, as the Apollo version above does. Otherwise it is sent unencrypted.
- **USB headsets on devices that can't use them**, such as the Chromecast with Google TV: game sound, microphone,
  volume and the volume wheel.
- **Your phone as a keyboard and touchpad.** During a game open the menu, choose *Phone* and scan the QR code once.
  Then reopen the saved page whenever you play. It has shortcuts such as Win+Tab too.
- **Voice typing.** Say "write" (or "scrivi"), dictate, then say "send" (or "invia"): the message is typed in the game's chat. Your own
  Whisper server on the PC does the transcription. Turn it on from the phone keyboard page.
- **A menu over the game**: move the sound between the TV and the headset, fix a stuck picture, show statistics,
  use the phone as a keyboard, or leave. The rest is under *More*.
- **Fixes for the Chromecast with Google TV**: a picture stuck with green blocks repairs itself, and leaving a game no longer
  risks restarting the device ([details](docs/investigations/2026-12-20-chromecast-green-and-reboots.md)).
- **English and Italian.**

What changed in each version: [CHANGELOG.md](CHANGELOG.md). Ideas for later: [TODO.md](TODO.md).

## Where it comes from

Opossum Play is a fork of [Artemis](https://github.com/ClassicOldSong/moonlight-android) by ClassicOldSong (once called Moonlight
Noir), which is a fork of [Moonlight for Android](https://github.com/moonlight-stream/moonlight-android). Most of what it does is their work: thank you.
The streaming library is [vefilippo/moonlight-common-c](https://github.com/vefilippo/moonlight-common-c), a fork of
Moonlight's with the encrypted microphone added.

The licence is the GNU General Public License, version 3: see [LICENSE.txt](LICENSE.txt).

The original authors of Moonlight for Android:

* [Cameron Gutman](https://github.com/cgutman)
* [Diego Waxemberg](https://github.com/dwaxemberg)
* [Aaron Neyer](https://github.com/Aaronneyer)
* [Andrew Hennessy](https://github.com/yetanothername)

Moonlight is the work of students at [Case Western](http://case.edu) and was
started as a project at [MHacks](http://mhacks.org).

## Build it yourself

1. Install JDK 17, Android Studio and the Android NDK.
2. In the cloned folder run `git submodule update --init --recursive`.
3. Create a file called `local.properties` there, with an `ndk.dir=` line that points to your NDK.
4. Run `./gradlew :app:assembleNonRoot_gameDebug`. This build type is the published app: it is called "debug" but isn't debuggable.

The icons, the TV banner and the store pictures are made from the SVGs in `scripts/brand/svg` with
`python scripts/brand/make_brand.py`.

### Making a release

Versions follow semantic versioning (`VERSION`, tags `vX.Y.Z`).

1. In `CHANGELOG.md` move `## Unreleased` to `## X.Y.Z — YYYY-MM-DD` and raise its "Next version" line.
2. Set `VERSION`, and `versionName` and `versionCode` (+1) in `app/build.gradle`.
3. Run `./gradlew :app:testNonRoot_gameDebugUnitTest`.
4. Commit `release: vX.Y.Z` and tag it with `git tag -a vX.Y.Z`. Push the branch, then the tag by name (`git push fork vX.Y.Z`).
   Don't use `--follow-tags`: it also pushes the tags of the projects this one comes from.
5. Build `assembleNonRoot_gameDebug` at the tag. Gradle names the files its own way, in `app/build/outputs/apk/nonRoot_game/debug`:
   rename the arm64-v8a one to `OpossumPlay-vX.Y.Z-arm64-v8a.apk` and the armeabi-v7a one to
   `OpossumPlay-vX.Y.Z-armeabi-v7a.apk`. Attach both to the GitHub release.

## Artemis's own README

*From here on, the text is by the author of Artemis, about Artemis. It is kept as written.*

An open source client for [Apollo](https://github.com/ClassicOldSong/Apollo)/[Sunshine](https://github.com/LizardByte/Sunshine).

Artemis Android will allow you to stream your collection of games from your Windows PC to your Android device,
whether in your own home or over the internet.

Artemis is currently the best fork of Moonlight with loads of optimizations for office usage.

A more seamless experience with virtual display will be Artemis paired with [Apollo](https://github.com/ClassicOldSong/Apollo).

### Features

If you switch back to the main stream version, you'll be missing the following awesome features which are very unlikely to be added there:

1. Custom virtual buttons with import and export support.
2. [Custom resolutions](https://github.com/moonlight-stream/moonlight-android/pull/1349).
3. Custom bitrates.
4. [Multiple mouse mode switching](https://github.com/moonlight-stream/moonlight-android/pull/1304) (normal mouse, [multi-touch](https://github.com/moonlight-stream/moonlight-android/pull/1364), touchpad, disabled, local cursor mode).
5. Optimized virtual gamepad skins and free joystick.
6. External monitor mode.
7. Joycon D-pad support.
8. Simplified performance information display.
9. [Game back menu](https://github.com/moonlight-stream/moonlight-android/pull/1171).
10. Custom shortcut commands.
11. Easy soft keyboard switching.
12. Portrait mode.
13. Display on top mode, useful for foldable phones.
14. [Virtual touchpad space and sensitivity adjustment](https://github.com/moonlight-stream/moonlight-android/issues/1348#issuecomment-2236344729) for playing right-click view games, such as Warcraft.
15. Force use device's own vibration motor (in case your gamepad's vibration is not effective).
16. Gamepad debugging page to view gamepad vibration and gyroscope information, as well as the app, Android and kernel version information.
17. Trackpad tap/scrolling support
18. Natural track pad mode with touch screen
19. Non-QWERTY keyboard layout support
20. Quick Meta key with physical BACK button
21. Frame rate lock fix for some devices
22. Video scale mode: Fit/Fill/Stretch
23. View pan/zoom support
24. Rotate screen in-game
25. Add option to quit app directly
26. Samsung DeX scrolling support
27. Proper click/scroll/right-click for trackpad on generic Android tablet when using local cursor
28. Virtual Display integration with [Apollo](https://github.com/ClassicOldSong/Apollo)
29. Server Command integration with [Apollo](https://github.com/ClassicOldSong/Apollo)
30. Clipboard sync (requires Apollo)
31. SBS 3D for external Displays (Using AI MiDaS v2 Lite)

### Disclaimer

This is the `go away` version of Moonlight Android.

I got kicked from Moonlight and Sunshine's Discord server literally for helping people out.

This is what I got for finding a bug, opened an issue, getting no response, troubleshoot myself, fixed the issue myself, shared it by PR to the main repo hoping my efforts can help someone else during the maintainance gap.

Yes, I'm going away. Fixes and improvements on this fork are not necessarily be merged to the main repo either. I have also started [a fork of Sunshine called Apollo](https://github.com/ClassicOldSong/Apollo) and will add useful features that will never get merged by the main repo shortly. [Apollo](https://github.com/ClassicOldSong/Apollo) and [Moonlight Noir](https://github.com/ClassicOldSong/moonlight-android) will no longer be compatible with OG Sunshine and OG Moonlight eventually, but they'll work even better with much more carefully designed features.

The main repo had stayed silent for 5 months, with nobody actually responding to issues, and people are getting totally no help besides the limited FAQ in their Discord server. I tried to answer issues and questions, solve problems within my ablilty but I got kicked out just for helping others.

**PRs for feature improvements are welcomed here unlike the main repo, your ideas are more likely to be appreciated and your efforts are actually being respected. We welcome people who can and willing to share their efforts, helping yourselves and other people in need.**

**Update**: They have contacted me and apologized for this incident, but the fact it **happened** still motivated me to start my own fork.

### Downloads of Artemis

* [Download APK directly](https://github.com/ClassicOldSong/moonlight-android/releases)
* With [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.limelight.noir%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FClassicOldSong%2Fmoonlight-android%22%2C%22author%22%3A%22ClassicOldSong%22%2C%22name%22%3A%22Artemis%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22nonRoot%5C%22%2C%5C%22matchGroutToUse%5C%22%3A%5C%22%241%5C%22%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22v(.%2B)%5C%22%7D%22%7D)
