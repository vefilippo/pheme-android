package com.limelight.home;

import android.content.Context;
import android.util.AttributeSet;
import android.view.ViewParent;
import android.widget.FrameLayout;

/** As wide as it is told, and as high as box art of that width (300 x 400). */
public class CoverFrame extends FrameLayout {
    public CoverFrame(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        for (ViewParent parent = getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof HomePage && ((HomePage) parent).coverWidth() > 0) {
                // Columns can differ by a pixel. All covers are as large as those of the narrowest: with another size, one
                // that is used again in another column would take a second frame to draw.
                width = ((HomePage) parent).coverWidth();
            }
        }
        int height = width * 4 / 3;
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }
}
