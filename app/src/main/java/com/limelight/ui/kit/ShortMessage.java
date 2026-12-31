package com.limelight.ui.kit;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.widget.TextView;
import android.widget.Toast;

import com.limelight.R;

/** A few words that go away by themselves: a toast in the app's look. Never for what the user has to act on. */
public final class ShortMessage {
    private ShortMessage() {}

    public static void show(Context context, int text, boolean longer) {
        show(context, context.getString(text), longer);
    }

    /** On a thread with a looper, as for any toast. */
    public static void show(Context context, CharSequence text, boolean longer) {
        Toast toast = Toast.makeText(context, text, longer ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        // From Android 11 the look of a toast is the system's while the app isn't in front: its own would not be shown at all
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || isInFront()) {
            Context themed = new ContextThemeWrapper(context.getApplicationContext(), R.style.Theme_Opossum);
            TextView view = (TextView) LayoutInflater.from(themed).inflate(R.layout.op_short_message, null);
            view.setText(text);
            toast.setView(view);
        }
        toast.show();
    }

    private static boolean isInFront() {
        ActivityManager.RunningAppProcessInfo state = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(state);
        return state.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }
}
