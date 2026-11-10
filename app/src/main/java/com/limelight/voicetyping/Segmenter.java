package com.limelight.voicetyping;

/**
 * Cuts 16 kHz audio into utterances using a {@link SpeechDetector}, with hysteresis: speech starts
 * on a frame at or above {@link #START_PROB} and ends after {@link #END_SILENCE_MS} of frames below
 * {@link #END_PROB}. Each utterance carries up to {@link #PRE_ROLL_MS} of audio before the speech
 * start and up to {@link #POST_PAD_MS} after the last speech frame, clipped to the audio available.
 * Utterances shorter than {@link #MIN_UTTERANCE_MS} are dropped; speech is force-cut at
 * {@link #MAX_UTTERANCE_MS} and segmenting continues with the next frame. Not thread-safe.
 */
public final class Segmenter {
    /** Receives segmentation events on the thread that calls {@link #push}. */
    public interface Listener {
        /** Speech started; {@code rms} is that of the first speech frame. */
        void onSpeechStart(long nowMs, double rms);

        /**
         * The first frame of the current utterance whose RMS reaches
         * {@link SafetyGates#MIN_COMMAND_RMS}; at most once per utterance. On a loud first speech
         * frame it follows {@link #onSpeechStart} straight away.
         */
        void onLoudSpeech(long nowMs);

        void onUtterance(Utterance u);
    }

    public static final float START_PROB = 0.5f;
    public static final float END_PROB = 0.35f;
    public static final int PRE_ROLL_MS = 300;
    public static final int POST_PAD_MS = 250;
    public static final int END_SILENCE_MS = 700;
    public static final int MIN_UTTERANCE_MS = 250;
    public static final int MAX_UTTERANCE_MS = 20_000;

    private static final int SAMPLE_RATE = 16_000;
    private static final int FRAME = SpeechDetector.FRAME;
    private static final int FRAME_MS = FRAME * 1000 / SAMPLE_RATE;
    private static final int PRE_ROLL_SAMPLES = PRE_ROLL_MS * SAMPLE_RATE / 1000;
    private static final int POST_PAD_SAMPLES = POST_PAD_MS * SAMPLE_RATE / 1000;
    /** Whole frames of silence that end speech: the first count reaching END_SILENCE_MS. */
    private static final int END_SILENCE_FRAMES = (END_SILENCE_MS + FRAME_MS - 1) / FRAME_MS;
    private static final int MAX_FRAMES = MAX_UTTERANCE_MS / FRAME_MS;

    private final SpeechDetector detector;
    private final Listener listener;

    private final short[] frame = new short[FRAME];
    private int frameFill;

    /** The most recent audio, used as pre-roll when speech starts. */
    private final short[] ring = new short[PRE_ROLL_SAMPLES];
    private int ringPos;
    private int ringCount;

    /** Audio of the current utterance: pre-roll then every frame since speech start. */
    private final short[] utterance = new short[PRE_ROLL_SAMPLES + MAX_FRAMES * FRAME];
    private boolean inSpeech;
    private int preRollLen;
    private int framesSinceStart;
    /** Frames from speech start to the last frame at or above END_PROB. */
    private int speechFrames;
    private int silentFrames;
    private double sumSquares;
    private double speechSumSquares;
    private double onsetRms;
    /** Frames from speech start to the first loud frame, or -1 before it. */
    private int loudFrame;

    public Segmenter(SpeechDetector detector, Listener listener) {
        this.detector = detector;
        this.listener = listener;
    }

    /** Feeds the first {@code count} samples of {@code pcm16k}, captured up to {@code nowMs}. */
    public void push(short[] pcm16k, int count, long nowMs) {
        int i = 0;
        while (i < count) {
            int n = Math.min(FRAME - frameFill, count - i);
            System.arraycopy(pcm16k, i, frame, frameFill, n);
            frameFill += n;
            i += n;
            if (frameFill == FRAME) {
                frameFill = 0;
                processFrame(nowMs);
            }
        }
    }

    private void processFrame(long nowMs) {
        float p = detector.probability(frame);
        double frameSquares = 0;
        for (short s : frame) frameSquares += (double) s * s;

        double rms = Math.sqrt(frameSquares / FRAME);
        if (!inSpeech && p >= START_PROB) {
            startUtterance();
            onsetRms = rms;
            listener.onSpeechStart(nowMs, rms);
        }
        if (inSpeech) {
            if (loudFrame < 0 && rms >= SafetyGates.MIN_COMMAND_RMS) {
                loudFrame = framesSinceStart;
                listener.onLoudSpeech(nowMs);
            }
            System.arraycopy(frame, 0, utterance, preRollLen + framesSinceStart * FRAME, FRAME);
            framesSinceStart++;
            sumSquares += frameSquares;
            if (p >= END_PROB) {
                speechFrames = framesSinceStart;
                speechSumSquares = sumSquares;
                silentFrames = 0;
            } else {
                silentFrames++;
            }
            if (silentFrames >= END_SILENCE_FRAMES) {
                endUtterance(nowMs);
            } else if (framesSinceStart >= MAX_FRAMES) {
                endUtterance(nowMs);
                // The next utterance continues the audio exactly: no pre-roll repeated from this one.
                ringCount = 0;
                return;
            }
        }
        appendToRing();
    }

    private void startUtterance() {
        inSpeech = true;
        preRollLen = ringCount;
        int oldest = (ringPos - ringCount + ring.length) % ring.length;
        int firstPart = Math.min(ringCount, ring.length - oldest);
        System.arraycopy(ring, oldest, utterance, 0, firstPart);
        System.arraycopy(ring, 0, utterance, firstPart, ringCount - firstPart);
        framesSinceStart = 0;
        speechFrames = 0;
        silentFrames = 0;
        sumSquares = 0;
        speechSumSquares = 0;
        loudFrame = -1;
    }

    private void endUtterance(long nowMs) {
        inSpeech = false;
        int speechMs = speechFrames * FRAME_MS;
        if (speechMs < MIN_UTTERANCE_MS) return;
        int speechEnd = preRollLen + speechFrames * FRAME;
        int recorded = preRollLen + framesSinceStart * FRAME;
        int length = Math.min(speechEnd + POST_PAD_SAMPLES, recorded);
        short[] pcm = new short[length];
        System.arraycopy(utterance, 0, pcm, 0, length);
        double rms = Math.sqrt(speechSumSquares / ((double) speechFrames * FRAME));
        int loudAfterMs = loudFrame < 0 ? -1 : loudFrame * FRAME_MS;
        listener.onUtterance(new Utterance(pcm, speechMs, rms, nowMs, onsetRms, loudAfterMs));
    }

    private void appendToRing() {
        // A frame (512) is always shorter than the ring (4800), so it wraps at most once.
        int first = Math.min(FRAME, ring.length - ringPos);
        System.arraycopy(frame, 0, ring, ringPos, first);
        System.arraycopy(frame, first, ring, 0, FRAME - first);
        ringPos = (ringPos + FRAME) % ring.length;
        ringCount = Math.min(ring.length, ringCount + FRAME);
    }
}
