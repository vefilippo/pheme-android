package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Dialog;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import androidx.test.platform.app.InstrumentationRegistry;

import org.robolectric.RuntimeEnvironment;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

import java.util.Arrays;

/** Checks that everything of a screen is on it: nothing cut off, nothing pushed out. */
public final class Fit {
    /** The screens to look at: a TV, and a phone upright and sideways. */
    public static final String[] SCREENS = {
            "w960dp-h540dp-land-television-xhdpi-notouch", "w360dp-h800dp-normal-port-xhdpi-finger", "w800dp-h360dp-normal-land-xhdpi-finger"};
    public static final float[] FONTS = {1, 1.3f};
    public static final String LONG_NAME = "The living-room computer with a very long name that somebody once typed in full";

    private Fit() {}

    /** Before the activity is made. */
    public static void screen(String qualifiers, String language, float font) {
        RuntimeEnvironment.setQualifiers(language + "-" + qualifiers);
        RuntimeEnvironment.setFontScale(font);
    }

    /** As a key does: Android then tells each window, and one where nothing has the focus gives it to something. */
    public static void leaveTouchMode(View decor) {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        ReflectionHelpers.callInstanceMethod(decor.getParent(), "ensureTouchModeLocally",
                ReflectionHelpers.ClassParameter.from(boolean.class, false));
        ShadowLooper.idleMainLooper();
    }

    /** @param mayEnd the ids of texts that may end in "…" */
    public static void check(String what, Dialog dialog, int... mayEnd) {
        ShadowLooper.idleMainLooper();
        assertTrue(what + ": not showing", dialog.isShowing());
        check(what, dialog.getWindow().getDecorView(), mayEnd);
    }

    public static void check(String what, View root, int... mayEnd) {
        assertTrue(what + ": no size", root.getWidth() > 0 && root.getHeight() > 0);
        check(what, root, root, false, mayEnd);
    }

    private static void check(String what, View root, View view, boolean scrolls, int[] mayEnd) {
        if (view.getVisibility() != View.VISIBLE || view instanceof WebView) {
            return;
        }
        if (view instanceof ViewGroup) {
            boolean inside = scrolls || view instanceof ScrollView || view instanceof RecyclerView;
            if (inside && !scrolls) {
                assertTrue(name(what, view) + ": no room to scroll in, " + view.getHeight(),
                        view.getHeight() >= 40 || ((ViewGroup) view).getChildAt(0).getHeight() <= view.getHeight());
            }
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                check(what, root, ((ViewGroup) view).getChildAt(i), inside, mayEnd);
            }
            return;
        }
        if (view.getWidth() == 0 && view.getHeight() == 0) {
            return;
        }
        String name = name(what, view);
        Rect seen = new Rect();
        boolean visible = view.getGlobalVisibleRect(seen);
        if (!scrolls) {
            assertTrue(name + ": out of sight", visible);
            assertEquals(name + ": cut off below or above", view.getHeight(), seen.height());
        }
        if (visible) {
            assertEquals(name + ": cut off at a side", view.getWidth(), seen.width());
        }
        if (view instanceof TextView && ((TextView) view).getLayout() != null && ((TextView) view).length() > 0) {
            TextView text = (TextView) view;
            int lines = text.getLayout().getLineCount();
            int needed = text.getLayout().getHeight() + text.getCompoundPaddingTop() + text.getCompoundPaddingBottom();
            boolean end = Arrays.stream(mayEnd).anyMatch(id -> id == text.getId());
            if (!end) {
                assertTrue(name + ": needs " + needed + ", has " + text.getHeight(), needed <= text.getHeight() + 1);
                assertEquals(name + ": ends in …", 0, text.getLayout().getEllipsisCount(lines - 1));
                // A word that is longer than the line is broken in the middle
                for (int i = 0; i < lines - 1; i++) {
                    char last = text.getLayout().getText().charAt(text.getLayout().getLineEnd(i) - 1);
                    assertTrue(name + ": breaks inside a word", !Character.isLetter(last)
                            || !Character.isLetter(text.getLayout().getText().charAt(text.getLayout().getLineEnd(i))));
                }
            }
        }
    }

    private static String name(String what, View view) {
        String id = view.getId() > 0 && view.getId() >>> 24 != 0 ? view.getResources().getResourceEntryName(view.getId()) : view.getClass().getSimpleName();
        return what + ", " + id + (view instanceof TextView ? " “" + ((TextView) view).getText() + "”" : "");
    }
}
