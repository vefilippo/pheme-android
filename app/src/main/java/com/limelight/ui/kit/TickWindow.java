package com.limelight.ui.kit;

import android.app.Dialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.TextView;

import androidx.core.util.Consumer;

import com.limelight.R;

import java.util.List;

/** A list to tick any number of things in, with Cancel and a button that goes on. */
public final class TickWindow {
    private TickWindow() {}

    /**
     * Shows the list with nothing ticked and the focus on its first item. Back and Cancel only close it.
     *
     * @param onDone gets, for each label, whether it is ticked. After the window has closed.
     * @return the dialog. As with {@link Question}, it isn't showing if the activity is finishing or has a sheet open.
     */
    public static Dialog show(Context context, CharSequence title, List<? extends CharSequence> labels, CharSequence doneLabel,
                              Consumer<boolean[]> onDone) {
        SheetDialog dialog = new SheetDialog(context, R.layout.op_input, title);
        ((TextView) dialog.findViewById(R.id.op_input_title)).setText(title);

        boolean[] ticked = new boolean[labels.size()];
        ViewGroup list = dialog.findViewById(R.id.op_input_fields);
        LayoutInflater inflater = LayoutInflater.from(dialog.getContext());
        for (int i = 0; i < ticked.length; i++) {
            int index = i;
            CheckedTextView row = (CheckedTextView) inflater.inflate(R.layout.op_sheet_item_checked, list, false);
            row.setText(labels.get(i));
            FocusOutline.apply(row, R.drawable.op_focus_control);
            row.setOnClickListener(v -> {
                row.toggle();
                ticked[index] = row.isChecked();
            });
            list.addView(row);
        }

        TextView cancel = dialog.findViewById(R.id.op_input_cancel);
        FocusOutline.apply(cancel, R.drawable.op_focus_pill);
        cancel.setOnClickListener(v -> dialog.dismiss());
        TextView done = dialog.findViewById(R.id.op_input_done);
        done.setText(doneLabel);
        FocusOutline.apply(done, R.drawable.op_focus_pill);
        done.setOnClickListener(v -> {
            // A second tap can still arrive after the first one closed the window
            if (dialog.isShowing()) {
                dialog.dismiss();
                onDone.accept(ticked);
            }
        });

        dialog.show();
        if (list.getChildCount() > 0) {
            list.getChildAt(0).requestFocus();
        }
        return dialog;
    }
}
