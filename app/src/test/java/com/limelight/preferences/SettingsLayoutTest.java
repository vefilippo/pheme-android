package com.limelight.preferences;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.limelight.R;
import com.limelight.SettingsBench;
import com.limelight.TestLogSuppressor;

import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** Real text measuring: nothing is cut, and nothing leaves the screen, in Italian and with large text. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class SettingsLayoutTest {
    private SettingsBench settings;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @After
    public void tearDown() {
        settings.close();
    }

    private void open(boolean tv, float fontScale) {
        RuntimeEnvironment.setFontScale(fontScale);
        settings = new SettingsBench(!tv);
        Shadows.shadowOf(settings.app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, !tv);
        Shadows.shadowOf(settings.app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_USB_HOST, true);
        settings.global().edit().putString("list_languages", "it").putString("list_resolution", "1280x720")
                .putString("voice_typing_server_url", "http://il-mio-computer-del-salotto.local:9000/trascrizione").commit();
        settings.open();
    }

    private int dp(float dp) {
        return Math.round(dp * settings.app.getResources().getDisplayMetrics().density);
    }

    private Rect onScreen(View view) {
        Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
        ((ViewGroup) settings.activity.getWindow().getDecorView()).offsetDescendantRectToMyCoords(view, bounds);
        return bounds;
    }

    private void assertWhole(View view) {
        if (view.getVisibility() != View.VISIBLE) {
            return;
        }
        View parent = (View) view.getParent();
        assertTrue(view + " sticks out", view.getLeft() >= 0 && view.getRight() <= parent.getWidth()
                && view.getTop() >= 0 && view.getBottom() <= parent.getHeight());
        if (view instanceof TextView && ((TextView) view).length() > 0) {
            TextView text = (TextView) view;
            Layout layout = text.getLayout();
            assertNotNull(text.getText().toString(), layout);
            assertTrue("Cut below: " + text.getText(), layout.getHeight() <= text.getHeight() - text.getCompoundPaddingTop() - text.getCompoundPaddingBottom());
            for (int i = 0; i < layout.getLineCount(); i++) {
                assertEquals("Shortened: " + text.getText(), 0, layout.getEllipsisCount(i));
                assertTrue("Cut at the side: " + text.getText(), layout.getLineMax(i) <= layout.getWidth() + 1);
            }
        } else if (view instanceof ViewGroup) {
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
                assertWhole(((ViewGroup) view).getChildAt(i));
            }
        }
    }

    private void assertAllRows() {
        for (SettingsGroups group : SettingsGroups.values()) {
            for (String key : group.keys) {
                if (settings.preference(key) != null) {
                    View row = settings.row(key);
                    // The list may show a part of the row only
                    assertTrue(key, row.getLeft() >= 0 && row.getRight() <= settings.list().getWidth());
                    for (int i = 0; i < ((ViewGroup) row).getChildCount(); i++) {
                        assertWhole(((ViewGroup) row).getChildAt(i));
                    }
                    assertTrue(key + " is too small to touch", row.getHeight() >= dp(48));
                }
            }
        }
        for (int i = 0; i < settings.groups().getChildCount(); i++) {
            if (settings.groups().isShown()) {
                assertWhole(settings.groups().getChildAt(i));
            }
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    public void tv_likeThePicture() {
        open(true, 1);
        assertEquals("Immagine", settings.groupNames().get(0));
        ViewGroup groups = settings.groups();
        Rect first = onScreen(groups.getChildAt(0)), last = onScreen(groups.getChildAt(groups.getChildCount() - 1));
        assertEquals(dp(48), first.left);
        assertEquals(dp(230), first.width());
        assertTrue("Not all groups fit: " + last, last.bottom <= dp(540 - 27));

        Rect row = onScreen(settings.row("list_resolution"));
        assertEquals("A row ends at the margin", dp(960 - 48), row.right);
        assertEquals("Groups and rows start on the same line", first.top, row.top);
        assertTrue(row.left >= first.right + dp(20));
        assertEquals(dp(27), onScreen(settings.activity.findViewById(R.id.op_settings_bar)).top);
        assertAllRows();
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    public void tv_theOutlineHasRoom_alsoAtTheEndsOfTheList() {
        open(true, 1);
        for (String key : new String[]{"video_format", "pref_debug_info"}) {
            View row = settings.row(key);
            row.requestFocus();
            SettingsBench.settle();
            assertTrue(row.getTop() >= dp(6) && onScreen(row).bottom <= dp(540 - 27));
            assertTrue(row.getLeft() >= dp(6) && row.getRight() <= settings.list().getWidth() - dp(6));
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    public void tv_theLastGroupKeepsTheMargin_alsoWhenTheyScroll() {
        open(true, 2f);
        View scroller = settings.activity.findViewById(R.id.op_settings_groups_scroller);
        assertTrue("They fit: nothing is tested", settings.groups().getHeight() > scroller.getHeight());
        for (int i = 0; i < settings.groups().getChildCount(); i++) {
            assertTrue(settings.focused(), onScreen(settings.focus()).bottom <= dp(540 - 27));
            settings.press(android.view.KeyEvent.KEYCODE_DPAD_DOWN);
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void groupsThatScroll_stayBelowTheTitle() {
        open(false, 1);
        int[] before = titlePixels();
        View scroller = settings.activity.findViewById(R.id.op_settings_groups_scroller);
        scroller.scrollBy(0, dp(60));
        SettingsBench.settle();
        assertTrue(scroller.getScrollY() > 0);
        org.junit.Assert.assertArrayEquals(before, titlePixels());
    }

    private int[] titlePixels() {
        View decor = settings.activity.getWindow().getDecorView();
        android.graphics.Bitmap picture = android.graphics.Bitmap.createBitmap(decor.getWidth(), decor.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        decor.draw(new android.graphics.Canvas(picture));
        Rect title = onScreen(settings.activity.findViewById(R.id.op_settings_title));
        int[] pixels = new int[title.width() * title.height()];
        picture.getPixels(pixels, 0, title.width(), title.left, title.top, title.width(), title.height());
        return pixels;
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")
    public void tv_largeText() {
        open(true, 1.3f);
        assertAllRows();
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void phoneUpright() {
        open(false, 1);
        assertAllRows();
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void phoneUpright_largestText() {
        open(false, 2f);
        assertAllRows();
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void phoneSideways_largeText() {
        open(false, 1.3f);
        assertAllRows();
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void profileEditor_showsALongNameAndItsButtons() {
        RuntimeEnvironment.setFontScale(1.3f);
        settings = new SettingsBench(true);
        settings.global().edit().putString("list_languages", "it").commit();
        settings.controller = org.robolectric.Robolectric.buildActivity(com.limelight.EditProfileActivity.class).setup();
        settings.activity = settings.controller.get();
        settings.activity.findViewById(R.id.op_settings_rename).performClick();
        SettingsBench.settle();
        SettingsBench.type("Televisione grande del salotto al primo piano");
        View bar = settings.activity.findViewById(R.id.op_settings_bar);
        assertWhole(bar);
        assertTrue(settings.activity.findViewById(R.id.op_settings_save).getHeight() >= dp(48));
        assertTrue(settings.groups().getHeight() > dp(300));
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void input_showsItsButtons_withLargeText() {
        open(false, 1.3f);
        settings.click("voice_typing_server_url");
        View decor = SettingsBench.dialog().getWindow().getDecorView();
        View ok = decor.findViewById(R.id.op_input_ok);
        Rect bounds = new Rect(0, 0, ok.getWidth(), ok.getHeight());
        ((ViewGroup) decor).offsetDescendantRectToMyCoords(ok, bounds);
        assertTrue(bounds + " in " + decor.getHeight(), ok.getHeight() >= dp(48) && bounds.bottom <= decor.getHeight());
    }

    private void turn(int widthDp, int heightDp) {
        RuntimeEnvironment.setQualifiers("+w" + widthDp + "dp-h" + heightDp + "dp-" + (widthDp > heightDp ? "land" : "port"));
        settings.controller.configurationChange();
        // Robolectric's window doesn't take its new size by itself
        View window = settings.activity.getWindow().getDecorView();
        window.measure(View.MeasureSpec.makeMeasureSpec(widthDp * 2, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightDp * 2, View.MeasureSpec.EXACTLY));
        window.layout(0, 0, widthDp * 2, heightDp * 2);
        SettingsBench.settle();
    }

    private void assertGroupInSight(int index) {
        View group = settings.groups().getChildAt(index);
        Rect seen = new Rect();
        assertTrue("Out of sight", group.getGlobalVisibleRect(seen));
        assertEquals("Partly out of sight", group.getHeight(), seen.height());
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void turningThePhone_theChosenGroupIsInSight() {
        open(false, 1);
        int last = settings.groups().getChildCount() - 1;
        settings.groups().getChildAt(last).performClick();
        SettingsBench.settle();
        turn(800, 360);
        assertTrue("They fit: nothing is tested", settings.groups().getHeight() > settings.activity.findViewById(R.id.op_settings_groups_scroller).getHeight());
        assertTrue(settings.groups().getChildAt(last).isSelected());
        assertGroupInSight(last);
    }

    /** Where the row's top is in the list. */
    private int topOf(String key) {
        return settings.list().findViewHolderForAdapterPosition(settings.rowKeys().indexOf(key)).itemView.getTop();
    }

    /** Some keyboards type digits as keys. Android then leaves touch mode, and looks for something to focus. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-port-xhdpi")
    public void savingATypedBitrate_leavesTheListWhereItIs() {
        open(false, 1);
        settings.row("edit_diy_bitrate");
        settings.list().scrollBy(0, dp(33));
        SettingsBench.settle();
        int top = topOf("edit_diy_bitrate");
        for (boolean keys : new boolean[]{false, true}) {
            settings.click("edit_diy_bitrate");
            if (keys) {
                com.limelight.ui.kit.Fit.leaveTouchMode(settings.activity.getWindow().getDecorView());
            }
            SettingsBench.type("48.5");
            assertEquals("48.5", settings.global().getString("edit_diy_bitrate", null));
            assertEquals("With keys: " + keys, top, topOf("edit_diy_bitrate"));
        }
        assertTrue(settings.focused(), settings.focused().startsWith("row "));
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    public void input_onAPhone_isTypedInOurWindow() {
        int own = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN;
        open(false, 1);
        settings.click("voice_typing_server_url");
        assertEquals(own, ((TextView) SettingsBench.dialog().findViewById(R.id.op_input_text)).getImeOptions() & own);
    }
}
