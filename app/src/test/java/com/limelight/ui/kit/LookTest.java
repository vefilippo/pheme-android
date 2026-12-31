package com.limelight.ui.kit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.R;
import com.limelight.TestLogSuppressor;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "mdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class LookTest {
    private static final int[] OUTLINES = {R.drawable.op_focus_card, R.drawable.op_focus_control, R.drawable.op_focus_pill};

    private Context context;
    private int accent;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_Opossum);
        accent = ContextCompat.getColor(context, R.color.op_accent);
    }

    @Test
    public void colours() {
        assertColour("#1D0F1D", R.color.op_bg);
        assertColour("#2A172A", R.color.op_surface);
        assertColour("#3B1F3A", R.color.op_surface_2);
        assertColour("#55354F", R.color.op_border);
        assertColour("#8E7A88", R.color.op_border_strong);
        assertColour("#FBF4E9", R.color.op_text);
        assertColour("#C4B2BD", R.color.op_text_muted);
        assertColour("#F2A33A", R.color.op_accent);
        assertColour("#1D0F1D", R.color.op_on_accent);
        assertColour("#FF8F4D", R.color.op_danger);
    }

    private void assertColour(String expected, int id) {
        assertEquals(context.getResources().getResourceName(id), Color.parseColor(expected), ContextCompat.getColor(context, id));
    }

    @Test
    public void theme_hasNoActionBarAndOurBackground() {
        TypedValue value = new TypedValue();
        assertTrue(context.getTheme().resolveAttribute(android.R.attr.windowBackground, value, true));
        assertEquals(Color.parseColor("#1D0F1D"), value.data);
        assertTrue(context.getTheme().resolveAttribute(androidx.appcompat.R.attr.windowActionBar, value, true));
        assertEquals(0, value.data);
    }

    @Test
    public void styles_useOurFonts() {
        assertFont(R.style.Opossum_Title, R.font.bricolage_grotesque_extrabold);
        assertFont(R.style.Opossum_Heading, R.font.bricolage_grotesque_semibold);
        assertFont(R.style.Opossum_Body, R.font.figtree_regular);
        assertFont(R.style.Opossum_Body_Strong, R.font.figtree_bold);
        assertFont(R.style.Opossum_Muted, R.font.figtree_regular);
        assertFont(R.style.Opossum_Pill, R.font.figtree_bold);
        assertFont(R.style.Opossum_Pill_Primary, R.font.figtree_bold);
        assertNotNull(ResourcesCompat.getFont(context, R.font.figtree_medium));
    }

    private void assertFont(int style, int font) {
        // Both names: Android reads its own from API 26, AppCompat reads the other on older versions
        Resources.Theme theme = new ContextThemeWrapper(context, style).getTheme();
        TypedValue ours = new TypedValue(), androids = new TypedValue();
        assertTrue(theme.resolveAttribute(androidx.appcompat.R.attr.fontFamily, ours, true));
        assertTrue(theme.resolveAttribute(android.R.attr.fontFamily, androids, true));
        assertEquals(font, ours.resourceId);
        assertEquals(font, androids.resourceId);
        assertNotNull(ResourcesCompat.getFont(context, font));
    }

    @Test
    public void text_isNeverSmallerThan13sp() {
        for (int size : new int[]{R.dimen.op_text_title, R.dimen.op_text_heading, R.dimen.op_text_body, R.dimen.op_text_muted_size}) {
            assertTrue(context.getResources().getDimension(size) >= 13);
        }
    }

    @Test
    @Config(qualifiers = "television-mdpi")
    public void margins_onTv() {
        assertEquals(48, context.getResources().getDimensionPixelSize(R.dimen.op_margin_horizontal));
        assertEquals(27, context.getResources().getDimensionPixelSize(R.dimen.op_margin_vertical));
    }

    @Test
    public void outlines_showOnlyWhenFocused() {
        int[][] others = {{}, {android.R.attr.state_enabled}, {android.R.attr.state_enabled, android.R.attr.state_pressed},
                {android.R.attr.state_enabled, android.R.attr.state_selected, android.R.attr.state_activated, android.R.attr.state_hovered}};
        for (int id : OUTLINES) {
            Drawable outline = ContextCompat.getDrawable(context, id);
            for (int[] state : others) {
                outline.setState(state);
                assertEquals(name(id), 0, painted(draw(outline)));
            }
            outline.setState(new int[]{android.R.attr.state_enabled, android.R.attr.state_focused});
            assertOutline(id, draw(outline));
            outline.setState(new int[]{android.R.attr.state_enabled, android.R.attr.state_selected, android.R.attr.state_focused});
            assertOutline(id, draw(outline));
            outline.setState(new int[0]);
            assertEquals(name(id), 0, painted(draw(outline)));
        }
    }

    @Test
    public void outline_ofAView_followsItsFocus() {
        for (int id : OUTLINES) {
            for (boolean asBackground : new boolean[]{false, true}) {
                FrameLayout parent = new FrameLayout(context);
                parent.setClipChildren(false);
                View view = new View(context);
                view.setFocusable(true);
                view.setFocusableInTouchMode(true);
                view.setBackgroundResource(R.drawable.op_card);
                view.setPadding(1, 2, 3, 4);
                View other = new View(context);
                other.setFocusable(true);
                other.setFocusableInTouchMode(true);
                parent.addView(view, new FrameLayout.LayoutParams(100, 60, 0));
                parent.addView(other, new FrameLayout.LayoutParams(1, 1, 0));
                ((FrameLayout.LayoutParams) view.getLayoutParams()).setMargins(20, 20, 0, 0);
                if (asBackground) {
                    FocusOutline.applyBehind(view, ContextCompat.getDrawable(context, id));
                    FocusOutline.applyBehind(view, ContextCompat.getDrawable(context, id));
                } else {
                    FocusOutline.apply(view, id);
                }
                parent.measure(View.MeasureSpec.makeMeasureSpec(140, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
                parent.layout(0, 0, 140, 100);

                assertTrue(other.requestFocus());
                Bitmap before = draw(parent);
                assertEquals(name(id), Color.TRANSPARENT, before.getPixel(70, 15));
                assertEquals(name(id), ContextCompat.getColor(context, R.color.op_surface), before.getPixel(70, 50));

                assertTrue(view.requestFocus());
                assertOutline(id, draw(parent));

                view.setSelected(true);
                assertEquals(name(id), ContextCompat.getColor(context, R.color.op_surface_2), draw(parent).getPixel(70, 50));

                view.setSelected(false);
                assertTrue(other.requestFocus());
                assertTrue(name(id), before.sameAs(draw(parent)));

                assertEquals(1, view.getPaddingLeft());
                assertEquals(2, view.getPaddingTop());
                assertEquals(3, view.getPaddingRight());
                assertEquals(4, view.getPaddingBottom());
            }
        }
    }

    /** What is drawn is 100 x 60 at 20, 20. Around it: 3 dp free, 3 dp of accent, nothing further out. */
    private void assertOutline(int id, Bitmap bitmap) {
        for (int distance = 1; distance <= 8; distance++) {
            int expected = distance >= 4 && distance <= 6 ? accent : Color.TRANSPARENT;
            assertEquals(name(id) + " above, " + distance, expected, bitmap.getPixel(70, 20 - distance));
            assertEquals(name(id) + " below, " + distance, expected, bitmap.getPixel(70, 79 + distance));
            assertEquals(name(id) + " left, " + distance, expected, bitmap.getPixel(20 - distance, 50));
            assertEquals(name(id) + " right, " + distance, expected, bitmap.getPixel(119 + distance, 50));
        }
    }

    private static Bitmap draw(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(140, 100, Bitmap.Config.ARGB_8888);
        drawable.setBounds(20, 20, 120, 80);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static Bitmap draw(View view) {
        Bitmap bitmap = Bitmap.createBitmap(140, 100, Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static int painted(Bitmap bitmap) {
        int count = 0;
        for (int y = 0; y < bitmap.getHeight(); y++) {
            for (int x = 0; x < bitmap.getWidth(); x++) {
                if (bitmap.getPixel(x, y) != Color.TRANSPARENT) count++;
            }
        }
        return count;
    }

    private String name(int id) {
        return context.getResources().getResourceEntryName(id);
    }

    @Test
    public void logoAndMascot_load() {
        for (int id : new int[]{R.drawable.op_logo, R.drawable.op_mascot_waiting}) {
            Drawable drawable = ContextCompat.getDrawable(context, id);
            assertTrue(drawable.getIntrinsicWidth() > drawable.getIntrinsicHeight());
            assertTrue(name(id), painted(draw(drawable)) > 0);
        }
    }

    @Test
    public void fontLicences_areInTheApp() throws Exception {
        for (String file : new String[]{"OFL-BricolageGrotesque.txt", "OFL-Figtree.txt"}) {
            context.getAssets().open("licences/" + file).close();
        }
    }

    @Test
    public void outline_replacesAndroidsOwnHighlight() {
        View plain = new View(context);
        FocusOutline.apply(plain, R.drawable.op_focus_control);
        assertFalse(plain.getDefaultFocusHighlightEnabled());

        // The outline is on a part, but the whole has the focus
        FrameLayout whole = new FrameLayout(context), beside = new FrameLayout(context);
        View part = new View(context);
        part.setDuplicateParentStateEnabled(true);
        whole.addView(part);
        beside.addView(whole);
        FocusOutline.apply(part, R.drawable.op_focus_control);
        assertFalse(whole.getDefaultFocusHighlightEnabled());
        assertTrue(beside.getDefaultFocusHighlightEnabled());
    }
}
