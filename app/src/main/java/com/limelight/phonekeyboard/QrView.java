package com.limelight.phonekeyboard;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import com.limelight.R;

/** A QR code, as large as fits up to op_qr_size: it only works when all of it is on screen. */
public class QrView extends View {
    private final int largest;
    @Nullable
    private String text;
    @Nullable
    private Bitmap code;
    @Nullable
    private Consumer<Configuration> onTurned;

    public QrView(Context context, AttributeSet attrs) {
        super(context, attrs);
        largest = getResources().getDimensionPixelSize(R.dimen.op_qr_size);
    }

    /** For the window around it, which hears nothing when the screen turns. */
    void setOnTurned(Consumer<Configuration> onTurned) {
        this.onTurned = onTurned;
    }

    @Override
    protected void onConfigurationChanged(Configuration screen) {
        super.onConfigurationChanged(screen);
        if (onTurned != null) {
            onTurned.accept(screen);
        }
    }

    public void setText(String text) {
        this.text = text;
        code = null;
        setContentDescription(text);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int size = Math.min(resolveSize(largest, widthSpec), resolveSize(largest, heightSpec));
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (text == null || getWidth() == 0) {
            return;
        }
        if (code == null || code.getWidth() != getWidth()) {
            // In its exact size, so that every square is sharp
            code = PairPhoneDialog.renderQr(text, getWidth());
        }
        canvas.drawBitmap(code, 0, 0, null);
    }
}
