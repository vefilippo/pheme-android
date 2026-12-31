package com.limelight.ui.kit;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ScrollView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDialog;

import com.limelight.R;

/**
 * A see-through window over the whole screen for what the app has to say or is doing. Unlike a {@link SheetDialog} it
 * opens whatever else is open: an error must not get lost because a menu is on screen. It closes by itself when its
 * activity is destroyed. Main thread only.
 */
public class WindowDialog extends AppCompatDialog {
    protected final Activity activity;
    @Nullable
    private Runnable onClosed;

    public WindowDialog(Activity activity, @LayoutRes int layout, CharSequence title) {
        super(activity, R.style.Theme_Opossum_Dialog);
        this.activity = activity;
        setContentView(layout);
        ScreenMargins.keep(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0));
        Window window = getWindow();
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        // For screen readers
        window.setTitle(title);
    }

    /** Runs once when the window closes, whatever closed it. */
    public void setOnClosed(@Nullable Runnable onClosed) {
        this.onClosed = onClosed;
    }

    /** What Back does. Without it Back only closes the window. */
    public void setOnBack(Runnable onBack) {
        getOnBackPressedDispatcher().addCallback(new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onBack.run();
            }
        });
    }

    /** Up and Down scroll the text while the focus is on this button. */
    protected static void scrollFrom(View button, ScrollView scroller) {
        button.setOnKeyListener((v, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN) {
                return false;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                scroller.arrowScroll(key == KeyEvent.KEYCODE_DPAD_UP ? View.FOCUS_UP : View.FOCUS_DOWN);
            }
            return true;
        });
    }

    /** Android 13 and later take Escape for cancel(): here it is Back. */
    @Override
    public boolean onKeyUp(int keyCode, @NonNull KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE && event.isTracking() && !event.isCanceled()) {
            getOnBackPressedDispatcher().onBackPressed();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    /** Does nothing if the activity is on its way out: there is no window to show it on. */
    @Override
    public void show() {
        if (isShowing() || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        // The window with the focus decides about the system bars, so over the stream they would come back
        getWindow().getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        activity.getApplication().registerActivityLifecycleCallbacks(whenDestroyed);
        super.show();
    }

    @Override
    public void dismiss() {
        if (!isShowing()) {
            return;
        }
        super.dismiss();
        activity.getApplication().unregisterActivityLifecycleCallbacks(whenDestroyed);
        Runnable closed = onClosed;
        onClosed = null;
        if (closed != null) {
            closed.run();
        }
    }

    private final Application.ActivityLifecycleCallbacks whenDestroyed = new Application.ActivityLifecycleCallbacks() {
        @Override
        public void onActivityDestroyed(@NonNull Activity destroyed) {
            if (destroyed == activity) {
                dismiss();
            }
        }

        @Override
        public void onActivityCreated(@NonNull Activity a, @Nullable Bundle state) {}
        @Override
        public void onActivityStarted(@NonNull Activity a) {}
        @Override
        public void onActivityResumed(@NonNull Activity a) {}
        @Override
        public void onActivityPaused(@NonNull Activity a) {}
        @Override
        public void onActivityStopped(@NonNull Activity a) {}
        @Override
        public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle state) {}
    };
}
