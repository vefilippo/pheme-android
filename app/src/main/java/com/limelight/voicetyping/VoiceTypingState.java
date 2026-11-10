package com.limelight.voicetyping;

import android.content.Context;
import android.content.SharedPreferences;

import com.limelight.LimeLog;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Process-wide voice typing switch and status. The switch is saved and stays on until the user
 * switches it off on the phone page, across streams and restarts. The status is reported by
 * whatever runs voice typing during a stream; it never carries transcript text.
 */
public final class VoiceTypingState {
    /** MIC_PROBLEM: voice typing can't use the microphone (no permission, capture failed). */
    public enum Status { OFF, WAITING_FOR_STREAM, LISTENING, MESSAGE_OPEN, SERVER_PROBLEM, SERVER_TOO_OLD, NOT_CONFIGURED, MIC_PROBLEM }

    /** Called on the thread that changed the switch. */
    public interface Listener {
        void onEnabledChanged(boolean on);
    }

    static final String PREFS = "voice_typing";
    static final String KEY_ENABLED = "enabled";

    private static VoiceTypingState instance;

    private final SharedPreferences prefs;
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final Object lock = new Object();
    private boolean enabled;
    private Status status = Status.OFF;
    private String detail = "";

    public static synchronized VoiceTypingState get(Context context) {
        if (instance == null) {
            instance = new VoiceTypingState(context.getApplicationContext()
                    .getSharedPreferences(PREFS, Context.MODE_PRIVATE));
        }
        return instance;
    }

    /** Use {@link #get(Context)} in the app; this is for tests. */
    public VoiceTypingState(SharedPreferences prefs) {
        this.prefs = prefs;
        this.enabled = prefs.getBoolean(KEY_ENABLED, false);
    }

    public boolean isEnabled() {
        synchronized (lock) {
            return enabled;
        }
    }

    /** Saves the switch and, if it changed, tells the listeners (a throwing one is logged and skipped). */
    public void setEnabled(boolean on) {
        synchronized (lock) {
            if (enabled == on) return;
            enabled = on;
            prefs.edit().putBoolean(KEY_ENABLED, on).apply();
        }
        for (Listener l : listeners) {
            try {
                l.onEnabledChanged(on);
            } catch (RuntimeException e) {
                // The switch is already saved; a failing listener must not fail the caller.
                LimeLog.warning("Voice typing listener failed: " + e.getClass().getSimpleName());
            }
        }
    }

    /**
     * OFF while switched off. While switched on: the last reported status, or WAITING_FOR_STREAM
     * when the last report was OFF (nothing is running).
     */
    public Status status() {
        synchronized (lock) {
            if (!enabled) return Status.OFF;
            return status == Status.OFF ? Status.WAITING_FOR_STREAM : status;
        }
    }

    /** Extra text for the status (for example the server address); "" while switched off. */
    public String detail() {
        synchronized (lock) {
            return enabled ? detail : "";
        }
    }

    /** Reports what voice typing is doing; detail may be null. Report OFF when the stream ends. */
    public void setStatus(Status s, String detail) {
        synchronized (lock) {
            this.status = s != null ? s : Status.OFF;
            this.detail = detail != null ? detail : "";
        }
    }

    public void addListener(Listener l) {
        if (l != null) listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }
}
