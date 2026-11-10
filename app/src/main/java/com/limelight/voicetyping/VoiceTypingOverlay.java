package com.limelight.voicetyping;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import com.limelight.R;

import java.util.Locale;

/**
 * Shows the voice typing state in a small TextView over the stream. Any thread may call it; the
 * view is updated on the main thread. Brief notices ("Inviato ✓" etc.) stay up for
 * {@link #NOTICE_MS} before the state that follows them is shown, unless the message changes in
 * the meantime (a countdown, or a new phrase), which replaces the notice at once. Message strings
 * follow the message language; the idle badge follows the app language.
 */
public final class VoiceTypingOverlay implements DictationMachine.Output {
    static final long NOTICE_MS = 1500;
    /** Message characters shown; longer text shows its end (about three lines of the overlay). */
    static final int MAX_TEXT_CHARS = 100;
    private static final String MIC = "🎙";
    private static final String ELLIPSIS = "…";

    private final TextView view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Resources appRes;
    private final Resources itRes;
    private final Resources enRes;
    private final Runnable endNotice = this::endNotice;

    // Main thread only.
    private boolean noticeShowing;
    /** The state that came right after the notice has arrived (and is waiting in deferred). */
    private boolean followUpSeen;
    private OverlayState deferred;
    /** The latest lasting state, shown or waiting behind a notice. */
    private OverlayState lasting = new OverlayState(OverlayState.Mode.IDLE, null, "", 0);
    /** Replaces the idle badge while set. */
    private String problem;

    public VoiceTypingOverlay(TextView view) {
        this.view = view;
        Context c = view.getContext();
        appRes = c.getResources();
        itRes = localized(c, "it");
        enRes = localized(c, "en");
        view.setFocusable(false);
        view.setFocusableInTouchMode(false);
        view.setClickable(false);
        view.setText(appRes.getString(R.string.voice_typing_overlay_idle));
    }

    @Override
    public void showOverlay(OverlayState s) {
        main.post(() -> apply(s));
    }

    /** Typing is the engine's job; the overlay only shows state. */
    @Override
    public void send(String text) {
    }

    /**
     * Shows a short problem line (e.g. "⚠ Whisper server unreachable") in place of the idle badge;
     * null clears it. An open message still takes the overlay; the line returns when idle.
     */
    public void setProblem(String text) {
        main.post(() -> {
            problem = text;
            if (!noticeShowing && lasting.mode == OverlayState.Mode.IDLE) {
                view.setText(lastingText(lasting));
            }
        });
    }

    /** Shows or hides (GONE) the overlay, e.g. while voice typing is switched off. */
    public void setShown(boolean shown) {
        main.post(() -> view.setVisibility(shown ? View.VISIBLE : View.GONE));
    }

    private void apply(OverlayState s) {
        if (isNotice(s.mode)) {
            view.setText(noticeText(s));
            noticeShowing = true;
            followUpSeen = false;
            deferred = null;
            main.removeCallbacks(endNotice);
            main.postDelayed(endNotice, NOTICE_MS);
            return;
        }
        lasting = s;
        if (noticeShowing) {
            // The machine follows each notice at once with the next lasting state: that one waits.
            // Later changes to an open message, and any countdown, replace the notice right away.
            boolean followUp = !followUpSeen;
            followUpSeen = true;
            boolean replaces = s.mode == OverlayState.Mode.COUNTDOWN
                    || (!followUp && s.mode != OverlayState.Mode.IDLE);
            if (!replaces) {
                deferred = s;
                return;
            }
            noticeShowing = false;
            deferred = null;
            main.removeCallbacks(endNotice);
        }
        view.setText(lastingText(s));
    }

    private void endNotice() {
        noticeShowing = false;
        if (deferred != null) {
            view.setText(lastingText(deferred));
            deferred = null;
        }
    }

    private String lastingText(OverlayState s) {
        switch (s.mode) {
            case COUNTDOWN:
                return res(s).getString(R.string.voice_typing_overlay_countdown, s.countdownSeconds);
            case OPEN:
            case TRANSCRIBING: {
                String lang = s.language != null ? s.language.toUpperCase(Locale.ROOT) + " · " : "";
                boolean busy = s.mode == OverlayState.Mode.TRANSCRIBING || s.text.isEmpty();
                return MIC + " " + lang + tail(s.text) + (busy ? ELLIPSIS : "");
            }
            default:
                return problem != null ? problem : appRes.getString(R.string.voice_typing_overlay_idle);
        }
    }

    private String noticeText(OverlayState s) {
        Resources r = res(s);
        switch (s.mode) {
            case SENT: return r.getString(R.string.voice_typing_overlay_sent);
            case CANCELLED: return r.getString(R.string.voice_typing_overlay_cancelled);
            case CANCELLED_SILENCE: return r.getString(R.string.voice_typing_overlay_cancelled_silence);
            case NOTHING_TO_SEND: return r.getString(R.string.voice_typing_overlay_nothing_to_send);
            case REPEAT_SEND: return r.getString(R.string.voice_typing_overlay_repeat_send);
            default: return r.getString(R.string.voice_typing_overlay_unclear);
        }
    }

    private Resources res(OverlayState s) {
        if ("it".equals(s.language)) return itRes;
        if ("en".equals(s.language)) return enRes;
        return appRes;
    }

    /** The end of the text when it is too long, starting on a whole code point. */
    static String tail(String text) {
        if (text.length() <= MAX_TEXT_CHARS) return text;
        int start = text.length() - MAX_TEXT_CHARS;
        if (Character.isLowSurrogate(text.charAt(start))) start++;
        return ELLIPSIS + text.substring(start);
    }

    private static boolean isNotice(OverlayState.Mode m) {
        switch (m) {
            case SENT:
            case CANCELLED:
            case CANCELLED_SILENCE:
            case NOTHING_TO_SEND:
            case REPEAT_SEND:
            case UNCLEAR:
                return true;
            default:
                return false;
        }
    }

    private static Resources localized(Context c, String language) {
        Configuration conf = new Configuration(c.getResources().getConfiguration());
        conf.setLocale(new Locale(language));
        return c.createConfigurationContext(conf).getResources();
    }
}
