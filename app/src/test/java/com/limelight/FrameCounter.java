package com.limelight;

import android.graphics.Picture;
import android.view.View;

/**
 * Counts what a window does from now on. Needs {@code GraphicsMode.Mode.NATIVE}.
 *
 * <p>Robolectric announces a frame but draws nothing. Its views then stay as they were before the frame, and one that
 * waits to be drawn asks for no other: every second frame would go unseen. So this draws them.
 */
public final class FrameCounter {
    public int layouts, frames;

    public FrameCounter(View window) {
        draw(window);
        window.getViewTreeObserver().addOnGlobalLayoutListener(() -> layouts++);
        window.getViewTreeObserver().addOnPreDrawListener(() -> {
            frames++;
            draw(window);
            return true;
        });
    }

    public void reset() {
        layouts = frames = 0;
    }

    /** Into a picture and not a bitmap, which can't take the covers: they are in the graphics memory. */
    private static void draw(View window) {
        Picture picture = new Picture();
        window.draw(picture.beginRecording(window.getWidth(), window.getHeight()));
        picture.endRecording();
    }
}
