package com.limelight.ui.kit;

import android.app.Dialog;
import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckedTextView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.limelight.R;

import java.util.List;

/** A list of actions over the current screen. */
public final class ActionSheet {
    private ActionSheet() {}

    /** Whether a sheet or a {@link Question} is open over this activity. Then no other one opens. */
    public static boolean isOpenOver(Context context) {
        return SheetDialog.isOpenOver(context);
    }

    /**
     * Shows the sheet with the focus on its first item. OK or a tap closes it and then reports the item's id. Back or a
     * tap outside only closes it.
     *
     * @param onDismiss runs once when the sheet closes, whatever closed it. After a pick it runs before onPick, so
     *                  onPick can open the next sheet.
     * @return the dialog. If the activity is finishing, or has a sheet or question open, it isn't showing, and nothing
     *         will be called.
     */
    public static Dialog show(Context context, CharSequence title, @Nullable CharSequence subtitle, List<ActionItem> items,
                              IntConsumer onPick, @Nullable Runnable onDismiss) {
        SheetDialog dialog = new SheetDialog(context, R.layout.op_action_sheet, title);
        dialog.setOnClosed(onDismiss);

        ((TextView) dialog.findViewById(R.id.op_sheet_title)).setText(title);
        TextView subtitleView = dialog.findViewById(R.id.op_sheet_subtitle);
        subtitleView.setText(subtitle);
        subtitleView.setVisibility(TextUtils.isEmpty(subtitle) ? View.GONE : View.VISIBLE);

        View outside = dialog.findViewById(R.id.op_sheet_outside);
        outside.setOnClickListener(v -> dialog.dismiss());
        // A click listener makes a view focusable
        outside.setFocusable(false);

        ViewGroup list = dialog.findViewById(R.id.op_sheet_items);
        LayoutInflater inflater = LayoutInflater.from(dialog.getContext());
        for (ActionItem item : items) {
            TextView row = (TextView) inflater.inflate(
                    item.checked == null ? R.layout.op_sheet_item : R.layout.op_sheet_item_checked, list, false);
            row.setText(item.label);
            if (item.danger) {
                row.setTextColor(ContextCompat.getColor(context, R.color.op_danger));
            }
            if (item.checked != null) {
                ((CheckedTextView) row).setChecked(item.checked);
            }
            FocusOutline.apply(row, R.drawable.op_focus_control);
            row.setOnClickListener(v -> {
                // A second tap can still arrive after the first one closed the sheet
                if (dialog.isShowing()) {
                    dialog.dismiss();
                    onPick.accept(item.id);
                }
            });
            list.addView(row);
        }

        dialog.show();
        if (list.getChildCount() > 0) {
            list.getChildAt(0).requestFocus();
        }
        return dialog;
    }
}
