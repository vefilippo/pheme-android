package com.limelight.preferences;

import android.app.Dialog;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.DigitsKeyListener;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDialog;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.limelight.R;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.ui.kit.Typing;

/**
 * Asks for a line of text. OK sends it as a fragment result with {@link #KEY} and {@link #TEXT}; Cancel and Back send nothing.
 * What was typed survives if Android closes the app meanwhile.
 */
public class TextInputDialog extends DialogFragment {
    static final String KEY = "key";
    public static final String TEXT = "text";
    private static final String TAG = "op_text_input";
    private static final String REQUEST = "request", TITLE = "title", MESSAGE = "message", TYPE = "type", MAX_LENGTH = "max";

    public TextInputDialog() {}

    /**
     * Does nothing if one is open already, or the screen is on its way out.
     *
     * @param request   the name the result is sent under
     * @param key       sent back with the result
     * @param inputType as in {@link EditText#setInputType}
     * @param maxLength 0 for any
     */
    public static void show(FragmentManager fragments, String request, @Nullable String key, CharSequence title,
                            @Nullable CharSequence message, @Nullable String text, int inputType, int maxLength) {
        if (fragments.isStateSaved() || fragments.isDestroyed() || fragments.findFragmentByTag(TAG) != null) {
            return;
        }
        Bundle args = new Bundle();
        args.putString(REQUEST, request);
        args.putString(KEY, key);
        args.putCharSequence(TITLE, title);
        args.putCharSequence(MESSAGE, message);
        args.putString(TEXT, text);
        args.putInt(TYPE, inputType);
        args.putInt(MAX_LENGTH, maxLength);
        TextInputDialog dialog = new TextInputDialog();
        dialog.setArguments(args);
        dialog.showNow(fragments, TAG);
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        Bundle args = requireArguments();
        AppCompatDialog dialog = new AppCompatDialog(requireContext(), R.style.Theme_Opossum_Dialog);
        dialog.setContentView(R.layout.op_settings_input);
        // No ScreenMargins: this window doesn't take over the activity's flags, so Android itself keeps it clear of bars and keyboard
        dialog.getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // For screen readers
        dialog.getWindow().setTitle(args.getCharSequence(TITLE));

        ((TextView) dialog.findViewById(R.id.op_input_title)).setText(args.getCharSequence(TITLE));
        TextView message = dialog.findViewById(R.id.op_input_message);
        message.setText(args.getCharSequence(MESSAGE));
        message.setVisibility(TextUtils.isEmpty(message.getText()) ? View.GONE : View.VISIBLE);

        EditText input = dialog.findViewById(R.id.op_input_text);
        int type = args.getInt(TYPE);
        input.setInputType(type);
        if (type == (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)) {
            // By itself the field drops a comma without a word, and 48,5 becomes 485
            input.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
            input.setRawInputType(type);
        }
        // Without the filter, what is there already is never cut
        input.setText(state != null ? state.getString(TEXT) : args.getString(TEXT));
        input.setSelection(input.length());
        if (args.getInt(MAX_LENGTH) > 0) {
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(args.getInt(MAX_LENGTH))});
        }
        Typing.inOurWindow(input);
        FocusOutline.apply(input, R.drawable.op_focus_control);
        input.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) {
                return false;
            }
            accept(input);
            return true;
        });

        View ok = dialog.findViewById(R.id.op_input_ok), cancel = dialog.findViewById(R.id.op_input_cancel);
        FocusOutline.apply(ok, R.drawable.op_focus_pill);
        FocusOutline.apply(cancel, R.drawable.op_focus_pill);
        ok.setOnClickListener(v -> accept(input));
        cancel.setOnClickListener(v -> dismissAllowingStateLoss());
        input.requestFocus();
        return dialog;
    }

    private void accept(EditText input) {
        // A second press can still arrive after the first one closed it
        if (!isAdded() || isRemoving() || isStateSaved()) {
            return;
        }
        Bundle result = new Bundle();
        result.putString(KEY, requireArguments().getString(KEY));
        result.putString(TEXT, input.getText().toString());
        FragmentManager fragments = getParentFragmentManager();
        String request = requireArguments().getString(REQUEST);
        dismissNow();
        fragments.setFragmentResult(request, result);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        Dialog dialog = getDialog();
        if (dialog != null) {
            out.putString(TEXT, ((EditText) dialog.findViewById(R.id.op_input_text)).getText().toString());
        }
    }
}
