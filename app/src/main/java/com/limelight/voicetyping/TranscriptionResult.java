package com.limelight.voicetyping;

/**
 * One utterance as returned by the transcription server. The confidence fields are null when the
 * server is too old to return them.
 */
public final class TranscriptionResult {
    public final String text;
    public final String language;
    /** Worst segment's no-speech probability. */
    public final Float noSpeechProb;
    /** Mean average log-probability. */
    public final Float avgLogprob;
    /** Worst segment's compression ratio. */
    public final Float compressionRatio;

    public TranscriptionResult(String text, String language, Float noSpeechProb,
                               Float avgLogprob, Float compressionRatio) {
        this.text = text;
        this.language = language;
        this.noSpeechProb = noSpeechProb;
        this.avgLogprob = avgLogprob;
        this.compressionRatio = compressionRatio;
    }

    /** True when the server returned any confidence value. */
    public boolean hasConfidence() {
        return noSpeechProb != null || avgLogprob != null || compressionRatio != null;
    }
}
