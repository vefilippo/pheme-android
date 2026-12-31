package com.limelight.ui.kit;

import android.app.Dialog;
import android.content.Context;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.limelight.R;

/** A yes-or-no question over the current screen. */
public final class Question {
    private Question() {}

    /**
     * Shows the question with the focus on No. Back means No; a tap outside does nothing. The question closes before
     * onYes or onNo runs. If something else closes it, such as the end of its activity or the caller's cancel(), neither runs.
     * Up and Down scroll a long message; the focus stays on the buttons.
     *
     * @param danger yes destroys something: its button gets the danger colour
     * @return the dialog. If the activity is finishing, or has a sheet or question open, it isn't showing, and nothing
     *         will be called.
     */
    public static Dialog show(Context context, CharSequence title, CharSequence message, CharSequence yesLabel, boolean danger,
                              Runnable onYes, @Nullable Runnable onNo) {
        SheetDialog dialog = new SheetDialog(context, R.layout.op_question, title);

        ((TextView) dialog.findViewById(R.id.op_question_title)).setText(title);
        ((TextView) dialog.findViewById(R.id.op_question_message)).setText(message);

        TextView yes = dialog.findViewById(R.id.op_question_yes);
        yes.setText(yesLabel);
        if (danger) {
            yes.setBackgroundResource(R.drawable.op_pill_danger);
            yes.setTextColor(ContextCompat.getColor(context, R.color.op_danger));
        }
        FocusOutline.apply(yes, R.drawable.op_focus_pill);
        yes.setOnClickListener(v -> answer(dialog, onYes));

        TextView no = dialog.findViewById(R.id.op_question_no);
        FocusOutline.apply(no, R.drawable.op_focus_pill);
        no.setOnClickListener(v -> answer(dialog, onNo));
        dialog.setOnBack(() -> answer(dialog, onNo));

        ScrollView scroller = dialog.findViewById(R.id.op_question_scroller);
        View.OnKeyListener scroll = (v, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                scroller.arrowScroll(key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
            }
            return true;
        };
        no.setOnKeyListener(scroll);
        yes.setOnKeyListener(scroll);

        dialog.show();
        no.requestFocus();
        return dialog;
    }

    private static void answer(Dialog dialog, @Nullable Runnable then) {
        // A second tap can still arrive after the first one closed the question
        if (dialog.isShowing()) {
            dialog.dismiss();
            if (then != null) {
                then.run();
            }
        }
    }
}
