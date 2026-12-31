package com.limelight.ui.kit;

import android.app.Activity;
import android.app.Dialog;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.limelight.R;

import java.util.ArrayList;
import java.util.List;

/** Asks for one or more lines of text, with Cancel and a button that goes on. Like a sheet, an activity has one at a time. */
public final class InputWindow {
    /** One line to fill in. */
    public static final class Field {
        final CharSequence label;
        final int inputType;
        final int maxLength;

        /** @param inputType of android.text.InputType */
        public Field(CharSequence label, int inputType, int maxLength) {
            this.label = label;
            this.inputType = inputType;
            this.maxLength = maxLength;
        }
    }

    /** Gets what was typed. */
    public interface Answer {
        /** What is wrong with it, in words for the user, or null if nothing is. */
        @Nullable
        CharSequence problem(List<String> values);

        /** After the window has closed. */
        void done(List<String> values);
    }

    private InputWindow() {}

    /**
     * @return the dialog. As with {@link Question}, it isn't showing if the activity is finishing or has a sheet open.
     */
    public static Dialog show(Activity activity, CharSequence title, List<Field> fields, CharSequence doneLabel, Answer answer) {
        SheetDialog dialog = new SheetDialog(activity, R.layout.op_input, title);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        ((TextView) dialog.findViewById(R.id.op_input_title)).setText(title);

        ViewGroup list = dialog.findViewById(R.id.op_input_fields);
        TextView error = dialog.findViewById(R.id.op_input_error);
        List<EditText> inputs = new ArrayList<>();
        Runnable submit = () -> {
            if (!dialog.isShowing()) {
                return;
            }
            List<String> values = new ArrayList<>();
            for (EditText input : inputs) {
                values.add(input.getText().toString());
            }
            CharSequence problem = answer.problem(values);
            error.setText(problem);
            error.setVisibility(problem == null ? View.GONE : View.VISIBLE);
            ((TextCard) dialog.findViewById(R.id.op_input_card)).showError();
            if (problem == null) {
                dialog.dismiss();
                answer.done(values);
            }
        };

        for (Field field : fields) {
            View row = LayoutInflater.from(dialog.getContext()).inflate(R.layout.op_input_field, list, false);
            TextView label = row.findViewById(R.id.op_input_label);
            EditText input = row.findViewById(R.id.op_input_value);
            // Each row has the same ids: the state of one must not go to the next, and the label needs its own field
            input.setId(View.generateViewId());
            label.setText(field.label);
            label.setLabelFor(input.getId());
            input.setInputType(field.inputType);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(field.maxLength)});
            boolean last = inputs.size() == fields.size() - 1;
            input.setImeOptions(last ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT);
            Typing.inOurWindow(input);
            if (last) {
                input.setOnEditorActionListener((v, action, event) -> {
                    if (action == EditorInfo.IME_ACTION_DONE) {
                        submit.run();
                        return true;
                    }
                    return false;
                });
            }
            FocusOutline.apply(input, R.drawable.op_focus_control);
            inputs.add(input);
            list.addView(row);
        }

        TextView cancel = dialog.findViewById(R.id.op_input_cancel);
        FocusOutline.apply(cancel, R.drawable.op_focus_pill);
        cancel.setOnClickListener(v -> dialog.dismiss());
        TextView done = dialog.findViewById(R.id.op_input_done);
        done.setText(doneLabel);
        FocusOutline.apply(done, R.drawable.op_focus_pill);
        done.setOnClickListener(v -> submit.run());

        dialog.show();
        if (!inputs.isEmpty()) {
            inputs.get(0).requestFocus();
        }
        return dialog;
    }
}
