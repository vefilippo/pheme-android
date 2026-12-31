package com.limelight.ui.kit;

import android.content.res.Resources;
import android.os.Build;
import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.limelight.R;

/**
 * For a window as large as the screen, or as wide: the page margins, and where Android's bars, a notch or the keyboard
 * are, their room too.
 */
public final class ScreenMargins {
    private ScreenMargins() {}

    /** @param outer the view around the card. Its padding becomes the margins. */
    public static void keep(View outer) {
        Resources resources = outer.getResources();
        int horizontal = resources.getDimensionPixelSize(R.dimen.op_margin_horizontal);
        int vertical = resources.getDimensionPixelSize(R.dimen.op_margin_vertical);
        int withKeyboard = resources.getDimensionPixelSize(R.dimen.op_margin_with_keyboard);
        outer.setPadding(horizontal, vertical, horizontal, vertical);
        ViewCompat.setOnApplyWindowInsetsListener(outer, (view, insets) -> {
            // Bars that are hidden, as over the stream, take no room. Asked for together, the largest counts, not the sum
            int types = WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout();
            Insets taken = insets.getInsets(keyboardIsOurs(insets) ? types | WindowInsetsCompat.Type.ime() : types);
            int edge = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom > 0 ? withKeyboard : vertical;
            view.setPadding(horizontal + taken.left, edge + taken.top, horizontal + taken.right, edge + taken.bottom);
            return insets;
        });
    }

    /**
     * The same for a page of a phone that {@link com.limelight.utils.UiHelper#notifyOpossumPage} already keeps clear of
     * the bars: only the keyboard's room is added. The activity's window has to ask to be resized.
     */
    public static void keepAboveKeyboard(View outer) {
        Resources resources = outer.getResources();
        int horizontal = resources.getDimensionPixelSize(R.dimen.op_margin_horizontal);
        int vertical = resources.getDimensionPixelSize(R.dimen.op_margin_vertical);
        int withKeyboard = resources.getDimensionPixelSize(R.dimen.op_margin_with_keyboard);
        ViewCompat.setOnApplyWindowInsetsListener(outer, (view, insets) -> {
            int keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            // The keyboard's room includes the bar's
            int more = keyboardIsOurs(insets)
                    ? Math.max(0, keyboard - insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom) : 0;
            int edge = keyboard > 0 ? withKeyboard : vertical;
            view.setPadding(horizontal, edge, horizontal, edge + more);
            return insets;
        });
    }

    /**
     * Whether the keyboard's room is still to be made. Before Android 11, androidx reports a keyboard also where Android
     * has made the room already and taken it out of the insets. With a notch these still come here, because of the notch.
     */
    @SuppressWarnings("deprecation")
    private static boolean keyboardIsOurs(WindowInsetsCompat insets) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R || insets.getSystemWindowInsets().bottom > 0;
    }
}
