package com.limelight.voicetyping;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * Silero VAD v5 (ONNX) speech detector. Each call feeds the model the last {@link #CONTEXT}
 * samples of the previous frame followed by the new {@link #FRAME} samples, and carries the
 * recurrent state between calls. Tensors are allocated once over direct buffers and the two state
 * tensors swap roles every call, so {@link #probability} allocates nothing. Not thread-safe;
 * {@link #close()} releases the native resources.
 */
public final class SileroSpeechDetector implements SpeechDetector, Closeable {
    static final String MODEL_ASSET = "voice_typing/silero_vad.onnx";
    private static final int CONTEXT = 64;
    private static final int INPUT = CONTEXT + FRAME;
    private static final int STATE_SIZE = 2 * 128;
    private static final long SAMPLE_RATE = 16000L;

    private final OrtSession session;
    private final FloatBuffer input = directFloats(INPUT);
    private final FloatBuffer[] state = {directFloats(STATE_SIZE), directFloats(STATE_SIZE)};
    private final FloatBuffer output = directFloats(1);
    private final OnnxTensor inputTensor;
    private final OnnxTensor[] stateTensors = new OnnxTensor[2];
    private final OnnxTensor outputTensor;
    private final OnnxTensor sampleRateTensor;
    private final Map<String, OnnxTensor> feeds = new HashMap<>(4);
    private final Map<String, OnnxTensor> pinnedOutputs = new HashMap<>(4);
    /** Index of the state tensor holding the current state; the other receives the next one. */
    private int current;

    public SileroSpeechDetector(Context c) throws IOException, OrtException {
        byte[] model = readAsset(c, MODEL_ASSET);
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(1);
            options.setInterOpNumThreads(1);
            // Any graph optimization level crashes ORT 1.20.0 on armeabi-v7a (SIGBUS, unaligned
            // read while optimizing the graph), so the model runs as stored.
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT);
            session = env.createSession(model, options);
        }
        try {
            inputTensor = OnnxTensor.createTensor(env, input, new long[] {1, INPUT});
            stateTensors[0] = OnnxTensor.createTensor(env, state[0], new long[] {2, 1, 128});
            stateTensors[1] = OnnxTensor.createTensor(env, state[1], new long[] {2, 1, 128});
            outputTensor = OnnxTensor.createTensor(env, output, new long[] {1, 1});
            sampleRateTensor = OnnxTensor.createTensor(env, SAMPLE_RATE);
        } catch (OrtException e) {
            close();
            throw e;
        }
        feeds.put("input", inputTensor);
        feeds.put("sr", sampleRateTensor);
        pinnedOutputs.put("output", outputTensor);
    }

    @Override
    public float probability(short[] frame16k) {
        for (int i = 0; i < CONTEXT; i++) {
            input.put(i, input.get(FRAME + i));
        }
        for (int i = 0; i < FRAME; i++) {
            input.put(CONTEXT + i, frame16k[i] / 32768f);
        }
        feeds.put("state", stateTensors[current]);
        pinnedOutputs.put("stateN", stateTensors[current ^ 1]);
        try (OrtSession.Result ignored = session.run(feeds, pinnedOutputs)) {
            current ^= 1;
            return output.get(0);
        } catch (OrtException e) {
            throw new IllegalStateException("Silero VAD inference failed", e);
        }
    }

    @Override
    public void reset() {
        for (int i = 0; i < INPUT; i++) {
            input.put(i, 0f);
        }
        for (int i = 0; i < STATE_SIZE; i++) {
            state[current].put(i, 0f);
        }
    }

    @Override
    public void close() {
        try {
            session.close();
        } catch (OrtException ignored) {
            // Nothing more to release.
        }
        closeQuietly(inputTensor);
        closeQuietly(stateTensors[0]);
        closeQuietly(stateTensors[1]);
        closeQuietly(outputTensor);
        closeQuietly(sampleRateTensor);
    }

    private static void closeQuietly(OnnxTensor t) {
        if (t != null) {
            t.close();
        }
    }

    private static FloatBuffer directFloats(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private static byte[] readAsset(Context c, String name) throws IOException {
        try (InputStream in = c.getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(in.available());
            byte[] buffer = new byte[16384];
            int n;
            while ((n = in.read(buffer)) > 0) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }
}
