# Silero VAD on the Chromecast with Google TV (2026-11-10)

**Outcome:** Voice typing uses `EnergySpeechDetector` (an RMS detector). Silero VAD averaged about 4.7 ms per 32 ms frame on the dongle, over the 3 ms budget, so it was removed along with its 8.2 MB of APK weight. To restore the working integration, start from commit `36dce441`: it has `SileroSpeechDetector` with preallocated tensors, the ONNX Runtime dependency and keep rule, and the model asset.

## Setup
- Device: Chromecast "sabrina", Android 14, armeabi-v7a, Cortex-A55, max 1.908 GHz, schedutil governor.
- Model: Silero VAD tag `v5.1.2`, file `src/silero_vad/data/silero_vad.onnx`, MIT, SHA-256 `2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f`.
- Model I/O: `input` [1,576] (64 context samples + 512 new), `state` [2,1,128], `sr` int64 scalar; outputs `output` [1,1] and `stateN`.
- Session: 1 intra-op thread, 1 inter-op thread.
- Method:
  - A temporary debug broadcast receiver ran 50 warm-up frames, then 6 runs of 1000 frames.
  - No stream was running. The app was in the foreground.
  - The frames were synthetic.

## Per-frame time

| Detector / configuration | mean ms | max ms |
|---|---|---|
| Silero, ORT 1.20.0, NO_OPT, upstream model, preallocated tensors | 4.63–4.91 | 5.6–18.2 |
| Same, tensors allocated on every call | 5.46–5.68 | 13.5–18.3 |
| Silero, ORT 1.20.0, NO_OPT, model pre-optimized offline (EXTENDED, saved by desktop ORT 1.31.1) | 3.41–3.64 | 4.4–8.8 |
| Silero, ORT 1.31.1 (minSdk 24, needs `overrideLibrary`, +12 MB), full optimization | 3.53–3.86 | 4.5–39 |
| `EnergySpeechDetector` | 0.0066 | 0.09 |

- Creating the Silero session took 530–810 ms.
- For comparison, the same model takes 0.11 ms per frame on a desktop x86 (NO_OPT).

## ORT crash on armeabi-v7a
- With ORT 1.20.0 and 1.19.2, `createSession` crashes with SIGBUS (BUS_ADRALN) inside `libonnxruntime.so` whenever graph optimization is on, at BASIC, EXTENDED or ALL.
- Loading from a byte[] and loading from a file path both crash.
- Only NO_OPT works. A Java catch cannot recover from the crash.
- ORT 1.20.0 is the last release with minSdk 21; 1.21.0 and later declare minSdk 24.
- ORT 1.31.1 does not crash with full optimization.

## APK size (armeabi-v7a debug, clean builds)
- Without ORT: 39,123,610 bytes. With ORT 1.20.0 and the model: 47,297,876 bytes, +8.2 MB.
- Compressed contributions: `libonnxruntime.so` 6.1 MB, the model 2.0 MB.
- ORT 1.31.1 would add about 12 MB more.
