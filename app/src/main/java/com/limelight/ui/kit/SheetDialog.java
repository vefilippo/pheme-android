package com.limelight.ui.kit;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDialog;

import com.limelight.R;

import java.util.HashSet;
import java.util.Set;

/**
 * What {@link ActionSheet} and {@link Question} share: a see-through window over the whole screen, with our theme
 * whatever the theme of the context is. It closes by itself when its activity is destroyed. An activity has one at a
 * time: until its window has the focus, a second key press or finger still reaches what is under it.
 */
class SheetDialog extends AppCompatDialog {
    /** The activities that have one open. Main thread only. */
    private static final Set<Activity> open = new HashSet<>();

    @Nullable
    private final Activity activity;
    @Nullable
    private Runnable onClosed;

    SheetDialog(Context context, @LayoutRes int layout, CharSequence title) {
        super(Device.withTvLook(context), R.style.Theme_Opossum_Dialog);
        activity = findActivity(context);
        setContentView(layout);
        ScreenMargins.keep(((ViewGroup) findViewById(android.R.id.content)).getChildAt(0));

        Window window = getWindow();
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
        // For screen readers
        window.setTitle(title);
    }

    static boolean isOpenOver(Context context) {
        return open.contains(findActivity(context));
    }

    /** Runs once when the sheet closes, before {@link #dismiss()} returns. */
    void setOnClosed(@Nullable Runnable onClosed) {
        this.onClosed = onClosed;
    }

    /** What Back does instead of closing. cancel() and dismiss() still only close. */
    void setOnBack(Runnable onBack) {
        getOnBackPressedDispatcher().addCallback(new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onBack.run();
            }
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

    /** Does nothing if the activity has another one open, or is on its way out: there is no window to show it on. */
    @Override
    public void show() {
        if (activity != null) {
            if (activity.isFinishing() || activity.isDestroyed() || !isShowing() && open.contains(activity)) {
                return;
            }
            // The window with the focus decides about the system bars, so over the stream they would come back
            getWindow().getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
            if (!isShowing()) {
                activity.getApplication().registerActivityLifecycleCallbacks(whenDestroyed);
            }
        }
        super.show();
        if (activity != null) {
            open.add(activity);
        }
    }

    @Override
    public void dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            new Handler(Looper.getMainLooper()).post(this::dismiss);
            return;
        }
        if (!isShowing()) {
            return;
        }
        super.dismiss();
        if (activity != null) {
            open.remove(activity);
            activity.getApplication().unregisterActivityLifecycleCallbacks(whenDestroyed);
        }
        Runnable closed = onClosed;
        onClosed = null;
        if (closed != null) {
            closed.run();
        }
    }

    @Nullable
    private static Activity findActivity(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) {
                return (Activity) context;
            }
            context = ((ContextWrapper) context).getBaseContext();
        }
        return null;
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
