package com.limelight.voicetyping;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class SegmenterTest {
    private static final int F = SpeechDetector.FRAME;
    private static final float S = 0.9f;
    private static final float Q = 0.0f;

    /** Returns a scripted probability per frame, then silence. */
    private static final class ScriptedDetector implements SpeechDetector {
        private final float[] probs;
        private int next;

        ScriptedDetector(float[] probs) { this.probs = probs; }

        @Override public float probability(short[] frame16k) {
            return next < probs.length ? probs[next++] : 0f;
        }

        @Override public void reset() {}
    }

    private static final class Recorder implements Segmenter.Listener {
        final List<Long> starts = new ArrayList<>();
        final List<Double> startRms = new ArrayList<>();
        final List<Utterance> utterances = new ArrayList<>();
        final List<Long> loud = new ArrayList<>();

        @Override public void onSpeechStart(long nowMs, double rms) {
            starts.add(nowMs);
            startRms.add(rms);
        }

        @Override public void onLoudSpeech(long nowMs) { loud.add(nowMs); }

        @Override public void onUtterance(Utterance u) { utterances.add(u); }
    }

    /** Builds a per-frame script from (frame count, probability) pairs. */
    private static float[] script(Object... runs) {
        List<Float> out = new ArrayList<>();
        for (int i = 0; i < runs.length; i += 2) {
            int n = (Integer) runs[i];
            float p = (Float) runs[i + 1];
            for (int k = 0; k < n; k++) out.add(p);
        }
        float[] a = new float[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    /** Pushes one frame at a time at 32 ms each; each sample holds its global index (mod 2^15). */
    private static Recorder runIndexed(float[] probs) {
        Recorder r = new Recorder();
        Segmenter seg = new Segmenter(new ScriptedDetector(probs), r);
        for (int f = 0; f < probs.length; f++) {
            short[] frame = new short[F];
            for (int i = 0; i < F; i++) frame[i] = (short) ((f * F + i) & 0x7fff);
            seg.push(frame, F, f * 32L);
        }
        return r;
    }

    /** Pushes in chunks of the given size; speech frames have amplitude 1000, silence 0. */
    private static Recorder runAmplitude(float[] probs, int chunk) {
        short[] all = new short[probs.length * F];
        for (int f = 0; f < probs.length; f++) {
            if (probs[f] >= Segmenter.END_PROB) {
                for (int i = 0; i < F; i++) all[f * F + i] = (short) (i % 2 == 0 ? 1000 : -1000);
            }
        }
        Recorder r = new Recorder();
        Segmenter seg = new Segmenter(new ScriptedDetector(probs), r);
        for (int off = 0; off < all.length; off += chunk) {
            int n = Math.min(chunk, all.length - off);
            short[] buf = new short[chunk + 7]; // larger than count: only count samples are used
            System.arraycopy(all, off, buf, 0, n);
            seg.push(buf, n, off / 16L);
        }
        return r;
    }

    /**
     * Pushes one frame at a time at 32 ms each; frames of each run have the given constant
     * amplitude, and are speech (probability S) when it is non-zero.
     */
    private static Recorder runLevels(int... runs) {
        Recorder r = new Recorder();
        List<Float> probs = new ArrayList<>();
        List<Short> amps = new ArrayList<>();
        for (int i = 0; i < runs.length; i += 2) {
            for (int k = 0; k < runs[i]; k++) {
                probs.add(runs[i + 1] != 0 ? S : Q);
                amps.add((short) runs[i + 1]);
            }
        }
        float[] p = new float[probs.size()];
        for (int i = 0; i < p.length; i++) p[i] = probs.get(i);
        Segmenter seg = new Segmenter(new ScriptedDetector(p), r);
        for (int f = 0; f < p.length; f++) {
            short[] frame = new short[F];
            Arrays.fill(frame, amps.get(f));
            seg.push(frame, F, f * 32L);
        }
        return r;
    }

    @Test public void loudOnsetIsReportedOnceWithTheStart() {
        Recorder r = runLevels(10, 0, 20, 3000, 25, 0);
        assertEquals(1, r.loud.size());
        assertEquals(320L, (long) r.loud.get(0));
        assertEquals(3000.0, r.utterances.get(0).onsetRms, 1e-6);
        assertEquals(0, r.utterances.get(0).loudAfterMs);
    }

    @Test public void rampedOnsetReportsTheFirstLoudFrame() {
        // Speech starts quietly (400) and turns loud (3000) four frames later.
        Recorder r = runLevels(10, 0, 4, 400, 16, 3000, 25, 0);
        assertEquals(1, r.starts.size());
        assertEquals(400.0, r.startRms.get(0), 1e-6);
        assertEquals(Arrays.asList(14 * 32L), r.loud);
        Utterance u = r.utterances.get(0);
        assertEquals(400.0, u.onsetRms, 1e-6);
        assertEquals(4 * 32, u.loudAfterMs);
    }

    @Test public void quietUtteranceHasNoLoudSpeech() {
        Recorder r = runLevels(10, 0, 20, 400, 25, 0);
        assertTrue(r.loud.isEmpty());
        assertEquals(-1, r.utterances.get(0).loudAfterMs);
    }

    @Test public void loudSpeechIsReportedPerUtterance() {
        Recorder r = runLevels(10, 0, 10, 3000, 30, 0, 2, 400, 10, 3000, 25, 0);
        assertEquals(2, r.utterances.size());
        assertEquals(Arrays.asList(320L, 52 * 32L), r.loud);
    }

    @Test public void oneUtteranceWithStartAtFirstSpeechFrame() {
        Recorder r = runIndexed(script(10, Q, 20, S, 25, Q));
        assertEquals(1, r.starts.size());
        assertEquals(320L, (long) r.starts.get(0));
        assertEquals(1, r.utterances.size());
        assertEquals(640, r.utterances.get(0).speechMs);
    }

    @Test public void pcmCoversPreRollSpeechAndPostPad() {
        Utterance u = runIndexed(script(10, Q, 20, S, 25, Q)).utterances.get(0);
        // 4800 samples of pre-roll (of 5120 available) + 20 speech frames + 4000 of post-pad.
        assertEquals(4800 + 20 * F + 4000, u.pcm16k.length);
        assertEquals(10 * F - 4800, u.pcm16k[0]);
        assertEquals(30 * F + 4000 - 1, u.pcm16k[u.pcm16k.length - 1]);
    }

    @Test public void preRollIsClippedToAvailableAudio() {
        Utterance u = runIndexed(script(2, Q, 20, S, 25, Q)).utterances.get(0);
        assertEquals(2 * F + 20 * F + 4000, u.pcm16k.length);
        assertEquals(0, u.pcm16k[0]);
    }

    @Test public void postPadIsClippedToAvailableAudioOnForceCut() {
        // Speech right up to the cut: no audio after the last speech frame to pad with.
        Utterance u = runIndexed(script(700, S)).utterances.get(0);
        assertEquals(625 * F, u.pcm16k.length);
    }

    @Test public void rmsIsOverSpeechFrames() {
        Recorder r = runAmplitude(script(10, Q, 20, S, 25, Q), F);
        assertEquals(1000.0, r.utterances.get(0).rms, 1e-6);
        assertEquals(1000.0, r.startRms.get(0), 1e-6);
    }

    @Test public void unalignedChunksGiveSameResult() {
        Recorder r = runAmplitude(script(10, Q, 20, S, 25, Q), 300);
        assertEquals(1, r.utterances.size());
        assertEquals(640, r.utterances.get(0).speechMs);
        assertEquals(4800 + 20 * F + 4000, r.utterances.get(0).pcm16k.length);
        assertEquals(1000.0, r.utterances.get(0).rms, 1e-6);
    }

    @Test public void endedAtIsTimeOfThePushThatEndedIt() {
        // Last speech frame is 29; the 22nd silent frame after it is frame 51.
        Utterance u = runIndexed(script(10, Q, 20, S, 25, Q)).utterances.get(0);
        assertEquals(51 * 32L, u.endedAtMs);
    }

    @Test public void dipAboveEndProbDoesNotEndSpeech() {
        Recorder r = runIndexed(script(10, S, 1, 0.4f, 10, S, 25, Q));
        assertEquals(1, r.starts.size());
        assertEquals(1, r.utterances.size());
        assertEquals(21 * 32, r.utterances.get(0).speechMs);
    }

    @Test public void pauseShorterThanEndSilenceDoesNotEndSpeech() {
        Recorder r = runIndexed(script(10, S, 21, 0.3f, 10, S, 25, Q));
        assertEquals(1, r.utterances.size());
        assertEquals(41 * 32, r.utterances.get(0).speechMs);
    }

    @Test public void probabilityBelowStartProbDoesNotStart() {
        Recorder r = runIndexed(script(30, 0.45f, 25, Q));
        assertTrue(r.starts.isEmpty());
        assertTrue(r.utterances.isEmpty());
    }

    @Test public void tooShortSpeechGivesNoUtterance() {
        Recorder r = runIndexed(script(10, Q, 6, S, 25, Q));
        assertEquals(1, r.starts.size());
        assertTrue(r.utterances.isEmpty());
    }

    @Test public void minimumLengthSpeechGivesUtterance() {
        Recorder r = runIndexed(script(10, Q, 8, S, 25, Q));
        assertEquals(1, r.utterances.size());
        assertEquals(256, r.utterances.get(0).speechMs);
    }

    @Test public void endNeedsSevenHundredMsOfSilence() {
        assertTrue(runIndexed(script(5, Q, 20, S, 21, Q)).utterances.isEmpty());
        assertEquals(1, runIndexed(script(5, Q, 20, S, 22, Q)).utterances.size());
    }

    @Test public void longSpeechIsForceCutAndSegmentingContinues() {
        // 21 s of speech = 657 frames: cut at 625 frames (20 s), the rest is a new utterance.
        Recorder r = runIndexed(script(10, Q, 657, S, 25, Q));
        assertEquals(2, r.starts.size());
        assertEquals(2, r.utterances.size());
        Utterance first = r.utterances.get(0);
        assertEquals(20_000, first.speechMs);
        assertEquals(4800 + 625 * F, first.pcm16k.length);
        Utterance second = r.utterances.get(1);
        assertEquals(32 * 32, second.speechMs);
        assertEquals((10 + 625) * 32L, (long) r.starts.get(1));
        // The second utterance continues exactly where the first was cut: no repeated audio.
        assertEquals(32 * F + 4000, second.pcm16k.length);
        assertEquals((first.pcm16k[first.pcm16k.length - 1] + 1) & 0x7fff, second.pcm16k[0]);
    }

    @Test public void twoUtterancesInARow() {
        Recorder r = runIndexed(script(10, Q, 20, S, 30, Q, 10, S, 25, Q));
        assertEquals(2, r.utterances.size());
        assertEquals(320, r.utterances.get(1).speechMs);
        assertEquals(4800 + 10 * F + 4000, r.utterances.get(1).pcm16k.length);
    }
}
