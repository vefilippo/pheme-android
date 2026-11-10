# Voice typing assets

## silero_vad.onnx

Silero VAD v5 voice activity detector.

- Source: https://github.com/snakers4/silero-vad, tag `v5.1.2`, file `src/silero_vad/data/silero_vad.onnx`
- Download URL: https://raw.githubusercontent.com/snakers4/silero-vad/v5.1.2/src/silero_vad/data/silero_vad.onnx
- SHA-256: `2623a2953f6ff3d2c1e61740c6cdb7168133479b267dfef114a4a3cc5bdd788f` (2,327,524 bytes)
- Inputs: `input` float [1, 576] (64 context + 512 new samples at 16 kHz, scaled to [-1, 1]),
  `state` float [2, 1, 128], `sr` int64 scalar (16000). Outputs: `output` float [1, 1], `stateN` float [2, 1, 128].
- License: MIT, Copyright (c) 2020-present Silero Team
  (https://github.com/snakers4/silero-vad/blob/v5.1.2/LICENSE).
