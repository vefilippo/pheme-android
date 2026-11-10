package com.limelight.voicetyping;

/** What the voice typing overlay should show. Immutable. */
public final class OverlayState {
    /**
     * IDLE, OPEN, TRANSCRIBING and COUNTDOWN are lasting states. The others are brief notices:
     * the machine always follows one with the lasting state that applies next.
     */
    public enum Mode {
        IDLE, OPEN, TRANSCRIBING, COUNTDOWN,
        SENT, CANCELLED, CANCELLED_SILENCE, NOTHING_TO_SEND, REPEAT_SEND, UNCLEAR
    }

    public final Mode mode;
    /** Message language, "it" or "en"; null when no message is open. */
    public final String language;
    /** The message so far; "" when no message is open. Never null. */
    public final String text;
    /** Seconds left in the send countdown; 0 outside COUNTDOWN. */
    public final int countdownSeconds;

    public OverlayState(Mode mode, String language, String text, int countdownSeconds) {
        this.mode = mode;
        this.language = language;
        this.text = text != null ? text : "";
        this.countdownSeconds = countdownSeconds;
    }

    boolean sameAs(OverlayState o) {
        return o != null && mode == o.mode && countdownSeconds == o.countdownSeconds
                && text.equals(o.text)
                && (language == null ? o.language == null : language.equals(o.language));
    }

    /** No message text, by design: transcripts are never logged. */
    @Override public String toString() {
        return "OverlayState{" + mode + ", " + language + ", textLength=" + text.length()
                + ", countdown=" + countdownSeconds + "}";
    }
}
