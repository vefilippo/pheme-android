package com.limelight.voicetyping;

import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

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
    /** Must match the CheckBoxPreference in preferences.xml. */
    public static final String HIDE_IDLE_PREF_KEY = "voice_typing_badge_hide_idle";
    /** Message characters shown; longer text shows its end (about three lines of the overlay). */
    static final int MAX_TEXT_CHARS = 100;
    private static final String MIC = "🎙";
    private static final String ELLIPSIS = "…";
    /** Close to the screen corner; the same on every side. */
    private static final int EDGE_MARGIN_DP = 8;

    private final TextView view;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Resources appRes;
    private final Resources itRes;
    private final Resources enRes;
    private final Runnable endNotice = this::endNotice;
    private final Drawable normalBackground;
    private final ColorStateList normalText;
    /** An alert problem (e.g. the crossed-out mic: headset mic off, sound on the TV) is on screen. */
    private boolean alertShowing;

    // Main thread only.
    private boolean noticeShowing;
    /** The state that came right after the notice has arrived (and is waiting in deferred). */
    private boolean followUpSeen;
    private OverlayState deferred;
    /** The latest lasting state, shown or waiting behind a notice. */
    private OverlayState lasting = new OverlayState(OverlayState.Mode.IDLE, null, "", 0);
    /** Replaces the idle badge while set. */
    private String problem;
    /** The problem stands out. */
    private boolean problemAlert;
    /** Voice typing is on during a stream (setShown). */
    private boolean shown;
    private boolean hideWhenIdle;
    /** The text on screen is the plain idle badge (no message, notice or problem). */
    private boolean idleBadgeShowing;

    public VoiceTypingOverlay(TextView view) {
        this.view = view;
        Context c = view.getContext();
        appRes = c.getResources();
        itRes = localized(c, "it");
        enRes = localized(c, "en");
        normalBackground = view.getBackground();
        normalText = view.getTextColors();
        view.setFocusable(false);
        view.setFocusableInTouchMode(false);
        view.setClickable(false);
        display(appRes.getString(R.string.voice_typing_overlay_idle), true, false);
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
        setProblem(text, false);
    }

    /** As {@link #setProblem(String)}; alert makes the line stand out. */
    public void setProblem(String text, boolean alert) {
        main.post(() -> {
            problem = text;
            problemAlert = text != null && alert;
            if (!noticeShowing && lasting.mode == OverlayState.Mode.IDLE) {
                showLasting(lasting);
            }
        });
    }

    /** Shows or hides (GONE) the overlay, e.g. while voice typing is switched off. */
    public void setShown(boolean shown) {
        main.post(() -> {
            this.shown = shown;
            updateVisibility();
        });
    }

    /**
     * true: the plain idle badge is hidden, so the overlay only appears while a message is open,
     * for a countdown, a notice or a problem line.
     */
    public void setHideWhenIdle(boolean hide) {
        main.post(() -> {
            hideWhenIdle = hide;
            updateVisibility();
        });
    }

    /** Moves the overlay to a screen corner. Its parent must be a FrameLayout. */
    public void setCorner(BadgeCorner corner) {
        main.post(() -> {
            ViewGroup.LayoutParams p = view.getLayoutParams();
            if (!(p instanceof FrameLayout.LayoutParams)) return;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) p;
            float dp = view.getResources().getDisplayMetrics().density;
            int edge = Math.round(EDGE_MARGIN_DP * dp);
            lp.gravity = corner.gravity();
            lp.leftMargin = edge;
            lp.rightMargin = edge;
            lp.setMarginStart(edge);
            lp.setMarginEnd(edge);
            lp.topMargin = corner.isTop() ? edge : 0;
            lp.bottomMargin = corner.isTop() ? 0 : edge;
            view.setLayoutParams(lp);
        });
    }

    private void showLasting(OverlayState s) {
        boolean idle = s.mode == OverlayState.Mode.IDLE;
        display(lastingText(s), idle && problem == null, idle && problemAlert);
    }

    private void display(String text, boolean idleBadge, boolean alert) {
        view.setText(text);
        if (alert != alertShowing) {
            alertShowing = alert;
            // A new background brings its own padding, which is none
            int left = view.getPaddingLeft(), top = view.getPaddingTop(), right = view.getPaddingRight(), bottom = view.getPaddingBottom();
            if (alert) {
                view.setBackgroundResource(R.drawable.op_overlay_alert);
                view.setTextColor(ContextCompat.getColor(view.getContext(), R.color.op_on_accent));
            } else {
                view.setBackground(normalBackground);
                view.setTextColor(normalText);
            }
            view.setPadding(left, top, right, bottom);
        }
        idleBadgeShowing = idleBadge;
        updateVisibility();
    }

    private void updateVisibility() {
        boolean visible = shown && !(hideWhenIdle && idleBadgeShowing);
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void apply(OverlayState s) {
        if (isNotice(s.mode)) {
            display(noticeText(s), false, false);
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
        showLasting(s);
    }

    private void endNotice() {
        noticeShowing = false;
        if (deferred != null) {
            showLasting(deferred);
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
