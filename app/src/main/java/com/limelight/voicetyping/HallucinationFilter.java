package com.limelight.voicetyping;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Known Whisper hallucinations (phrases it emits on silence or noise). An utterance is dropped
 * when its whole normalized text is one of them, starts with "sottotitoli", or is empty.
 */
public final class HallucinationFilter {
    /** Normalized phrases; edit freely. "…" and "..." normalize to empty and are caught below. */
    private static final Set<String> PHRASES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "grazie",
            "grazie a tutti",
            "grazie per la visione",
            "thank you",
            "thanks for watching",
            "you",
            "bye")));

    private static final String SUBTITLES_PREFIX = "sottotitoli";

    private HallucinationFilter() {}

    public static boolean isHallucination(String text) {
        String n = Keywords.normalize(text);
        return n.isEmpty() || n.startsWith(SUBTITLES_PREFIX) || PHRASES.contains(n);
    }
}
