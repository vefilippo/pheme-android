package com.limelight.home;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatImageView;

/**
 * The picture on a cover. Its frame decides its size, so another picture needs no layout. An ImageView asks for one, and
 * that would be the whole page's: once for each cover that arrives while the focus moves.
 */
public final class ArtView extends AppCompatImageView {
    private boolean changesPicture;

    public ArtView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public void setImageDrawable(@Nullable Drawable drawable) {
        changesPicture = getWidth() > 0;
        super.setImageDrawable(drawable);
        changesPicture = false;
    }

    @Override
    public void requestLayout() {
        if (!changesPicture) {
            super.requestLayout();
        }
    }
}
