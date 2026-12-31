package com.limelight.ui.kit;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.widget.ScrollView;

import com.limelight.R;

/** Scrolls so far that the focused view is in sight together with its outline. Never takes the focus itself. */
public class OutlineScrollView extends ScrollView {
    private final int room;

    public OutlineScrollView(Context context, AttributeSet attrs) {
        super(context, attrs);
        room = getResources().getDimensionPixelSize(R.dimen.op_focus_room);
        setFocusable(false);
        // Android's own move takes 250 ms
        setSmoothScrollingEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    @Override
    protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
        Rect withOutline = new Rect(rect);
        withOutline.inset(0, -room);
        return super.computeScrollDeltaToGetChildRectOnScreen(withOutline);
    }
}
