package com.limelight.ui.kit;

import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.content.res.AppCompatResources;

/**
 * Puts the focus outline on a view: {@code FocusOutline.apply(card, R.drawable.op_focus_card)}, once, after the view
 * has its background. Don't use android:foreground in a layout: before API 23 only a FrameLayout reads it.
 *
 * <p>The outline is drawn around the view, not over it. So every parent up to one with room to spare needs
 * android:clipChildren="false", and android:clipToPadding="false" if the room is its padding. The room is
 * {@code R.dimen.op_focus_room} on each side. In a scrolling page use {@link OutlineScrollView}.
 *
 * <p>To outline only a part of what is focused, such as the cover of a game, put it on that part and give the part
 * android:duplicateParentState="true". It has to be in its parent by then.
 */
public final class FocusOutline {
    private FocusOutline() {}

    public static void apply(View view, @DrawableRes int outline) {
        Drawable drawable = AppCompatResources.getDrawable(view.getContext(), outline);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            view.setForeground(drawable);
        } else {
            applyBehind(view, drawable);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            switchOffAndroidsHighlight(view);
        }
        view.removeOnLayoutChangeListener(FITS_SIZE);
        view.addOnLayoutChangeListener(FITS_SIZE);
    }

    /**
     * Android fits both drawables to a new size only while it draws the view. They then ask to be drawn again, which
     * costs a second frame. Done before, it is part of the first.
     */
    private static final View.OnLayoutChangeListener FITS_SIZE = (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
        int width = right - left, height = bottom - top;
        if (width == oldRight - oldLeft && height == oldBottom - oldTop) {
            return;
        }
        if (view.getBackground() != null) {
            view.getBackground().setBounds(0, 0, width, height);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && view.getForeground() != null) {
            view.getForeground().setBounds(0, 0, width, height);
        }
    };

    /**
     * Except on TVs, Android puts a box of its own over what has the focus, if that view has no look for it itself. So
     * this is for the view with the outline, and for the one it gets its state from.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private static void switchOffAndroidsHighlight(View view) {
        view.setDefaultFocusHighlightEnabled(false);
        if (view.isDuplicateParentStateEnabled() && view.getParent() instanceof View) {
            switchOffAndroidsHighlight((View) view.getParent());
        }
    }

    /**
     * For API 21 and 22: a layer of the background. It looks the same, because the outline is outside the view.
     * A background set later takes the outline away.
     */
    @VisibleForTesting
    static void applyBehind(View view, Drawable outline) {
        int left = view.getPaddingLeft(), top = view.getPaddingTop();
        int right = view.getPaddingRight(), bottom = view.getPaddingBottom();

        Drawable background = view.getBackground();
        // The view lets go of the old background first, or it would later cut its link with the new one
        view.setBackground(null);
        if (background instanceof WithOutline) {
            background = ((WithOutline) background).background;
        }
        view.setBackground(new WithOutline(background, outline));
        view.setPadding(left, top, right, bottom);
    }

    private static final class WithOutline extends LayerDrawable {
        final Drawable background;

        WithOutline(Drawable background, Drawable outline) {
            super(background == null ? new Drawable[]{outline} : new Drawable[]{background, outline});
            this.background = background;
        }
    }
}
