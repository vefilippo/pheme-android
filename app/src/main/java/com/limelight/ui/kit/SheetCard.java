package com.limelight.ui.kit;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.widget.LinearLayout;

import com.limelight.R;

/** The card of a sheet or a question. It fills the width up to opMaxWidth. */
public class SheetCard extends LinearLayout {
    private final int maxWidth;

    public SheetCard(Context context, AttributeSet attrs) {
        super(context, attrs);
        TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.SheetCard);
        maxWidth = values.getDimensionPixelSize(R.styleable.SheetCard_opMaxWidth, Integer.MAX_VALUE);
        values.recycle();

        setOrientation(VERTICAL);
        setBackgroundResource(R.drawable.op_sheet);
        // A touch on the card is not a touch outside it
        setClickable(true);
        setFocusable(false);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getSize(widthSpec) > maxWidth) {
            widthSpec = MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.getMode(widthSpec));
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
