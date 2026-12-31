# To do

Ideas for Opossum Play that are not started yet. Background for both: on the Chromecast with Google TV the
limit is the size of each frame (bitrate ÷ frame rate), not the Mbps: keyframes larger than the
256 KB receive buffer never arrive intact (see
[docs/investigations/2026-12-20-chromecast-green-and-reboots.md](docs/investigations/2026-12-20-chromecast-green-and-reboots.md)).
Measured on 2026-12-20: 1440p120 at 45 Mbps and 4K60 at 35 Mbps work; 4K60 at 45 Mbps freezes.

## Dynamic bitrate during a stream

Lower the bitrate when frames start getting lost (kernel `RcvbufErrors`, keyframes that never arrive)
and raise it again slowly when the stream is clean, instead of the fixed bitrate chosen at stream
start.

- Needs all three pieces: a "change bitrate" control message in moonlight-common-c and in the
  Apollo fork, Apollo reconfiguring the AMF encoder mid-stream (costs a keyframe each time), and
  the step-down/step-up logic in Opossum Play.
- Upstream disabled the old dynamic bitrate on purpose: it "tends to bounce between min and max and
  never settle" (`moonlight-common-c/src/SdpGenerator.c`). The controller needs hysteresis.
- Packet pacing in Apollo (send each frame slower than its fixed 800 Mbps, `src/stream.cpp:1593`)
  attacks the same cause and may make this unnecessary: try that first.

## Suggest a better resolution / frame rate / bitrate

Tell the user when the settings don't fit the device, instead of a frozen picture or a bare
"-5" error:

- Before streaming: if the decoder cannot do the chosen mode (the Amlogic HEVC decoder rejects
  4K at 120 FPS), say so and offer the nearest mode that works (4K60).
- If the display is 60 Hz and 120 FPS is chosen, point out that half the frames are thrown away
  and each frame gets half the bits.
- After a stream where keyframes got stuck, suggest a lower bitrate or resolution for this
  device next time (remember what worked per device).
