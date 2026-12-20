# Green picture and reboots on the Chromecast with Google TV (2026-12-20)

## Symptoms

On the Chromecast with Google TV 4K (Amlogic S905D3G, Android 14, kernel 5.15), Pheme 1.2.0
streaming HEVC from Apollo:

- The picture sometimes freezes with green blocks and stays that way until "Refresh video" is
  pressed or the stream is reconnected.
- Sometimes the dongle freezes and then reboots.

Forcing H.264 made things worse (more packet loss at the same picture quality), so HEVC stays.

## How it was measured

Over wireless adb with the debug build:

- `getprop sys.boot.reason` and `persist.sys.boot.reason.history` for the reboot cause.
- `adb bugreport`, whose "LAST KMSG" section holds the previous boot's kernel log
  (`/sys/fs/pstore/console-ramoops-0`, unreadable from a plain adb shell).
- `adb logcat -b main,system,crash` streamed to the PC during a stream and its exit, so a crash
  could not lose it.

## Reboots: kernel panic in the Amlogic decoder driver

The boot reason for at least the last five boots was `kernel_panic,oops:_fatal_exception`.
The previous boot's kernel log:

```
Unable to handle kernel paging request at virtual address dead000000000100
pc : buf_core_reset+0x78/0x1b0 [amvdec_ports]
Call trace:
 buf_core_reset [amvdec_ports]
 vb2ops_vdec_stop_streaming [amvdec_ports]
 vb2_core_streamoff / v4l2_m2m_streamoff
 vidioc_decoder_streamoff [amvdec_ports]
Kernel panic - not syncing: Oops: Fatal exception
```

`dead000000000100` is the kernel's `LIST_POISON1`: the driver walked a list entry that had
already been removed. Its buffer list was corrupted before the decoder was stopped
(`STREAMOFF`), which happens on `MediaCodec.flush()`, `stop()` and `release()`.

The app-side trigger was a "decoder watchdog" block inherited from upstream Artemis (commit
3c8b9600, meant for MediaTek decoders that fall asleep). It was placed after the renderer's
`while (!stopping)` loop, and its `lastOutputNs` was never updated on output. So it never ran
during a stream; it ran once at every stream exit and called `videoDecoder.flush()`. common-c
calls the renderer's `stop()` before it stops the threads that submit frames, so that flush could
overlap a frame still being queued, right before `release()`. Logcat at a stream exit:

```
12:00:49.238  W LimeLog: Decoder watchdog: no output >1.2s, flushing codec to recover...
12:00:49.243  I C2VdecComponent: "[flush_sm] flush mode:0"
12:00:49.401  I C2VdecComponent: "[release]"
12:00:49.401  I C2VdecComponent: "[stop]"
```

That exit did not crash: the race is lost only sometimes. The watchdog is removed. Plex users
report the same dongle rebooting after leaving HEVC video, so the driver may still panic now and
then without this flush; the app no longer adds an extra, racing `STREAMOFF`.

## Green picture: decoder stuck, visible from the app

Caught live during a stream, with no network loss around it:

```
11:56:24.988  I VDA: "error frame id: 20932, maybe need check"
11:56:24.991  I C2VdecComponent: ... discard bitstream id:20932 count:1
...
11:56:52.842  I LimeLog: Refresh video: requesting an IDR frame from the menu
11:56:52.870  I C2VdecComponent: ... discard bitstream id:22600 count:1669   (last one)
```

For those 28 seconds the vendor counters went from `INs=20968, OUTs=20931` to
`INs=22593, OUTs=20931`: the decoder accepted 1,625 frames and output none. The app's render
logging went from 3,585 lines in the 28 seconds before to one.

The December investigation concluded the app could not see this state, because the
"discard bitstream" lines are in the vendor log only. It can: input keeps being queued and
nothing comes out. `DecoderStallDetector` now watches for that (at least 10 input frames and
500 ms with no output, after the stream's first output frame). The renderer then returns
`DR_NEED_IDR` from `submitDecodeUnit`, so common-c asks the host for an IDR frame and drops the
frames that would only keep the corruption going until it arrives. While the decoder stays
stuck, the request repeats at most once a second. A host that sends nothing (static desktop) is
not a stall. The "Refresh video" menu entry stays.

## App closed after "Refresh video" at 45 Mbps: keyframe request storm

During the test session "Refresh video" was pressed by mistake at 45 Mbps while the picture was
fine. The keyframe the host sent was lost, and so was every following one: the lost frames were
3-4 FEC blocks of ~200 shards each (keyframes; normal frames are one block), almost always
missing the middle block, which is the receive buffer (256 KB, see the 2026-11-08 FEC
investigation) overflowing mid-burst. common-c asked for a new IDR frame on every lost frame:
about 300 requests in 15 seconds, no keyframe arriving intact. Pheme used 105-164 % CPU, the
main thread stopped answering key events, and Android closed the app with an ANR
("Input dispatching timed out ... Waited 5819ms for KeyEvent"; main thread in
`HardwareRenderer.nSyncAndDrawFrame`, no deadlock). The stall detector did not fire: the
decoder was fine.

common-c now sends at most one IDR request per 500 ms (`IdrRequestPacing.h`, test in
`moonlight-common-c/tests/`, run on the dongle). The first request still goes out at once.
Lowering the bitrate (30 Mbps instead of 45) makes keyframes small enough to arrive intact.

## Hardware note

These are bugs in the dongle's Amlogic decoder and driver. Devices with a different decoder
(Nvidia Shield, Google TV Streamer with MediaTek) should not hit them.
