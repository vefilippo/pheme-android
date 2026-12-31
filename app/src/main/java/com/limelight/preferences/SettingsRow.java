package com.limelight.preferences;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.ui.kit.Device;
import com.limelight.ui.kit.FocusOutline;

/**
 * One row of the settings. Its value takes at most a part of the width, so title and help always have room. A row that is
 * switched off can still have the focus: arrows move by one row everywhere, and people can read what is off.
 */
public class SettingsRow extends LinearLayout {
    private static final float VALUE_SHARE = 0.42f;
    private static final float OFF_ALPHA = 0.45f;
    private static final float NOWHERE = -1;

    private boolean off;
    /** Where the click that is on its way was, or NOWHERE if a key made it. */
    private float clickX = NOWHERE;

    public SettingsRow(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        FocusOutline.apply(this, R.drawable.op_focus_control);
        View slider = findViewById(R.id.op_settings_slider);
        if (slider != null && !Device.hasTouch(getContext())) {
            slider.setVisibility(GONE);
        }
    }

    /** Call each time the row gets its setting. */
    void setOff(boolean off) {
        this.off = off;
        if (off) {
            setClickable(false);
        }
        // Not the row itself: that would dim its outline
        for (int i = 0; i < getChildCount(); i++) {
            getChildAt(i).setAlpha(off ? OFF_ALPHA : 1);
        }
        View slider = findViewById(R.id.op_settings_slider);
        if (slider != null) {
            slider.setEnabled(!off);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        clickX = NOWHERE;
        if (off) {
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                case KeyEvent.KEYCODE_SPACE:
                    return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        clickX = event.getActionMasked() == MotionEvent.ACTION_UP ? event.getX() : NOWHERE;
        return super.onTouchEvent(event);
    }

    /**
     * For a click on a number where there is no bar to drag: -1 on the left side, 1 on the right side, 0 if it came from a
     * key. On the value itself its own arrows count.
     */
    int takeClickedSide() {
        float x = clickX;
        clickX = NOWHERE;
        View slider = findViewById(R.id.op_settings_slider), value = findViewById(R.id.op_settings_value);
        if (x == NOWHERE || slider == null || slider.getVisibility() == VISIBLE) {
            return 0;
        }
        Rect bounds = new Rect(0, 0, value.getWidth(), value.getHeight());
        offsetDescendantRectToMyCoords(value, bounds);
        float middle = x >= bounds.left && x < bounds.right ? bounds.exactCenterX() : getWidth() / 2f;
        return x < middle ? -1 : 1;
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setEnabled(!off);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        TextView value = findViewById(R.id.op_settings_value);
        if (value != null) {
            int inside = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            value.setMaxWidth(Math.round(inside * VALUE_SHARE));
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
