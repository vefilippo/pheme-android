package com.limelight.utils;

import android.app.Activity;

import androidx.annotation.Nullable;

import com.limelight.ui.kit.ProgressWindow;

import java.util.ArrayList;
import java.util.List;

/**
 * Says what the app is busy with, over a screen. Every method can be called on any thread, at any time: also before the
 * window is there, after it has closed, and while its screen is closing.
 */
public class SpinnerDialog {
    /** Those on screen. Main thread only. */
    private static final List<SpinnerDialog> open = new ArrayList<>();

    private final Activity activity;
    private final boolean finish;
    // Main thread only
    private String message;
    @Nullable
    private ProgressWindow window;
    private boolean closed;

    private SpinnerDialog(Activity activity, String message, boolean finish) {
        this.activity = activity;
        this.message = message;
        this.finish = finish;
    }

    /** @param finish Back ends the activity. Otherwise Back does nothing. */
    public static SpinnerDialog displayDialog(Activity activity, String title, String message, boolean finish) {
        SpinnerDialog spinner = new SpinnerDialog(activity, message, finish);
        activity.runOnUiThread(() -> spinner.show(title));
        return spinner;
    }

    /** On the main thread. */
    public static void closeDialogs(Activity activity) {
        for (SpinnerDialog spinner : new ArrayList<>(open)) {
            if (spinner.activity == activity) {
                spinner.close();
            }
        }
    }

    public void dismiss() {
        activity.runOnUiThread(this::close);
    }

    public void setMessage(String message) {
        activity.runOnUiThread(() -> {
            this.message = message;
            if (window != null) {
                window.setMessage(message);
            }
        });
    }

    private void show(String title) {
        if (closed || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        window = new ProgressWindow(activity, title, message, finish ? activity::finish : null);
        window.setOnClosed(() -> open.remove(this));
        open.add(this);
        window.show();
    }

    private void close() {
        closed = true;
        if (window != null) {
            window.dismiss();
        }
    }
}
