package com.limelight.ui.kit;

import android.app.Activity;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.limelight.R;

/** Something takes a while. */
public final class ProgressWindow extends WindowDialog {
    private final TextView text;

    /** @param onBack after Back has closed the window. Without it, Back does nothing. */
    public ProgressWindow(Activity activity, CharSequence title, CharSequence message, @Nullable Runnable onBack) {
        super(activity, R.layout.op_progress, title);
        ((TextView) findViewById(R.id.op_progress_title)).setText(title);
        text = findViewById(R.id.op_progress_text);
        text.setText(message);
        setOnBack(() -> {
            if (onBack != null && isShowing()) {
                dismiss();
                onBack.run();
            }
        });
    }

    public void setMessage(CharSequence message) {
        text.setText(message);
    }
}
