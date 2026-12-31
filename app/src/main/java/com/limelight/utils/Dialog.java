package com.limelight.utils;

import android.app.Activity;

import androidx.annotation.Nullable;

import com.limelight.R;
import com.limelight.ui.kit.MessageWindow;

import java.util.ArrayList;
import java.util.List;

/**
 * A message with OK and Help over a screen. It can be asked for on any thread. Back does what OK does, so an error whose
 * OK leaves the screen does it on Back too.
 */
public class Dialog {
    /** Those on screen. Main thread only. */
    private static final List<Dialog> open = new ArrayList<>();

    private final Activity activity;
    private final Runnable runOnDismiss;
    @Nullable
    private MessageWindow window;
    private boolean closed;

    private Dialog(Activity activity, Runnable runOnDismiss) {
        this.activity = activity;
        this.runOnDismiss = runOnDismiss;
    }

    /**
     * Closes the windows of this activity only. A screen often stops after the next one has come up, and that one may
     * have something to say by then. On the main thread.
     */
    public static void closeDialogs(Activity activity) {
        for (Dialog dialog : new ArrayList<>(open)) {
            if (dialog.activity == activity) {
                dialog.close();
            }
        }
    }

    /** Closes only this window, or keeps it from opening. On the main thread. */
    public void close() {
        closed = true;
        if (window != null) {
            window.dismiss();
        }
    }

    public static Dialog displayDialog(Activity activity, String title, String message, boolean endAfterDismiss) {
        return displayDialog(activity, title, message, () -> {
            if (endAfterDismiss) {
                activity.finish();
            }
        });
    }

    public static Dialog displayDialog(Activity activity, String title, String message, Runnable runOnDismiss) {
        return display(activity, title, message, null, runOnDismiss);
    }

    /** With a PIN in digits that can be read from the sofa. */
    public static Dialog displayPin(Activity activity, String title, String pin, String message) {
        return display(activity, title, message, pin, () -> { });
    }

    private static Dialog display(Activity activity, String title, String message, @Nullable String pin, Runnable runOnDismiss) {
        Dialog dialog = new Dialog(activity, runOnDismiss);
        activity.runOnUiThread(() -> dialog.show(title, message, pin));
        return dialog;
    }

    private void show(String title, String message, @Nullable String pin) {
        if (closed || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        window = new MessageWindow(activity, title, message, pin, runOnDismiss);
        window.setOther(activity.getString(R.string.help), () -> {
            runOnDismiss.run();
            HelpLauncher.launchTroubleshooting(activity);
        });
        window.setOnClosed(() -> open.remove(this));
        open.add(this);
        window.show();
    }
}
