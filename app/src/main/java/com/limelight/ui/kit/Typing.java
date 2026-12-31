package com.limelight.ui.kit;

import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

/** What the fields of our windows have in common. */
public final class Typing {
    private Typing() {}

    /**
     * On a phone held sideways the keyboard would cover the window with a large typing view of its own, and with it what
     * is wrong with the text. Not on a TV: some keyboards there are made to fill the screen. After setImeOptions().
     */
    public static void inOurWindow(TextView field) {
        if (!Device.isTv(field.getContext())) {
            field.setImeOptions(field.getImeOptions() | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        }
    }
}
