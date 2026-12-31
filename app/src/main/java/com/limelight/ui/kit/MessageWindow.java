package com.limelight.ui.kit;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.limelight.R;

/** Something the user has to know, with OK and maybe one more button. The text scrolls; the buttons stay, and the title if there is room. */
public final class MessageWindow extends WindowDialog {
    /**
     * @param code a PIN to read from the sofa, or null
     * @param onOk after OK and after Back. Not when something else closes the window.
     */
    public MessageWindow(Activity activity, CharSequence title, CharSequence message, @Nullable String code, @Nullable Runnable onOk) {
        super(activity, R.layout.op_message, title);
        ((TextView) findViewById(R.id.op_message_title)).setText(title);
        ((TextView) findViewById(R.id.op_message_text)).setText(message);
        if (code != null) {
            TextView large = findViewById(R.id.op_message_code);
            large.setText(code);
            // One digit at a time, not a number
            large.setContentDescription(code.replaceAll("(.)(?=.)", "$1 "));
            large.setVisibility(View.VISIBLE);
        }
        TextView ok = findViewById(R.id.op_message_ok);
        prepare(ok, onOk);
        startOn(ok);
        setOnBack(() -> close(onOk));
    }

    /**
     * Opened by touch, nothing has the focus. With the first key Android then takes the first button it finds, and that
     * would be the other one.
     */
    private static void startOn(View button) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            button.setFocusedByDefault(true);
        } else {
            // It says so before it looks for a button, so this comes after
            button.getViewTreeObserver().addOnTouchModeChangeListener(touch -> {
                if (!touch) {
                    button.post(button::requestFocus);
                }
            });
        }
    }

    /** A second button, left of OK. It closes the window too. */
    public void setOther(CharSequence label, Runnable onOther) {
        TextView other = findViewById(R.id.op_message_other);
        other.setText(label);
        other.setVisibility(View.VISIBLE);
        prepare(other, onOther);
    }

    private void prepare(TextView button, @Nullable Runnable then) {
        FocusOutline.apply(button, R.drawable.op_focus_pill);
        scrollFrom(button, (ScrollView) findViewById(R.id.op_message_scroller));
        button.setOnClickListener(v -> close(then));
    }

    private void close(@Nullable Runnable then) {
        // A second tap can still arrive after the first one closed the window
        if (isShowing()) {
            dismiss();
            if (then != null) {
                then.run();
            }
        }
    }

    @Override
    public void show() {
        super.show();
        findViewById(R.id.op_message_ok).requestFocus();
    }
}
