package com.limelight.home;

import static com.limelight.home.HomeBench.dialog;
import static com.limelight.home.HomeBench.games;
import static com.limelight.home.HomeBench.pc;
import static com.limelight.home.HomeBench.settle;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.ui.kit.Fit;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.HashMap;
import java.util.UUID;

/** Whole outlines, and room where it belongs, on a TV and on phones. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = HomeLooksTest.TV, shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class HomeLooksTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    static final String TV = "w960dp-h540dp-television-xhdpi";
    private static final String BOX = "w960dp-h540dp-xhdpi";
    private static final String UPRIGHT = "w360dp-h800dp-port-xhdpi", SIDEWAYS = "w800dp-h360dp-land-xhdpi";
    private static final int[] PILLS = {R.id.profilesButton, R.id.helpButton, R.id.settingsButton, R.id.manuallyAddPc};
    /** Pixels in a dp. */
    private static final int DP = 2;

    private HomeBench home;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        home = new HomeBench();
    }

    @After
    public void tearDown() {
        ProfilesManager.getInstance().setActive(null);
        if (home.controller != null && !home.activity.isDestroyed()) {
            home.controller.pause().stop().destroy();
        }
    }

    private void open(int consoles) {
        for (int i = 1; i <= consoles; i++) {
            home.save(pc("pc" + i, "PC " + i)).rawAppList = games("One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight");
        }
        home.app.getSharedPreferences("Home", 0).edit().putString("last_console", "pc1").commit();
        home.open();
    }

    private static int[] place(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return at;
    }

    private int width() {
        return home.activity.getWindow().getDecorView().getWidth();
    }

    /** The accent is on all four sides of what has the focus, 3 to 6 dp outside it. The very edge of a round end is blurred.. */
    private void assertWholeOutline() {
        View focus = home.focus(), cover = focus.findViewById(R.id.op_game_cover), view = cover != null ? cover : focus;
        View root = home.activity.getWindow().getDecorView();
        Bitmap picture = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(picture));
        int left = place(view)[0], top = place(view)[1], right = left + view.getWidth() - 1, bottom = top + view.getHeight() - 1;
        int accent = ContextCompat.getColor(home.activity, R.color.op_accent);
        for (int distance : new int[]{4 * DP, 6 * DP - 1}) {
            String where = home.focused() + " at " + left + "," + top + "-" + right + "," + bottom + ", " + distance + " px ";
            assertTrue(where + "is off the screen", left >= distance && top >= distance && right + distance < root.getWidth()
                    && bottom + distance < root.getHeight());
            assertEquals(where + "left", accent, picture.getPixel(left - distance, (top + bottom) / 2));
            assertEquals(where + "right", accent, picture.getPixel(right + distance, (top + bottom) / 2));
            assertEquals(where + "above", accent, picture.getPixel((left + right) / 2, top - distance));
            assertEquals(where + "below", accent, picture.getPixel((left + right) / 2, bottom + distance));
        }
    }

    private void assertOutlinesAreWhole(int margin) {
        open(5);
        for (int i = 1; i <= 5; i++) {
            assertEquals("pc PC " + i, home.focused());
            assertCardBetweenTheMargins(margin);
            home.press(i < 5 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_DOWN);
        }
        for (int i = 0; i < 8; i++) {
            assertTrue(home.focused(), home.focused().startsWith("game "));
            assertWholeOutline();
            home.press(i % 2 == 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_DOWN);
        }
        while (!home.focused().startsWith("pc ")) {
            home.press(KeyEvent.KEYCODE_DPAD_UP);
        }
        for (int i = 0; i < 4; i++) {
            home.press(KeyEvent.KEYCODE_DPAD_RIGHT);
        }
        for (int i = 5; i >= 1; i--) {
            assertEquals("pc PC " + i, home.focused());
            assertCardBetweenTheMargins(margin);
            home.press(KeyEvent.KEYCODE_DPAD_LEFT);
        }
        for (int id : PILLS) {
            home.activity.findViewById(id).requestFocus();
            settle();
            assertWholeOutline();
        }
    }

    private void assertCardBetweenTheMargins(int margin) {
        View card = home.focus();
        String where = home.focused() + " from " + place(card)[0] + " to " + (place(card)[0] + card.getWidth());
        assertTrue(where, place(card)[0] >= margin * DP && place(card)[0] + card.getWidth() <= width() - margin * DP);
        assertWholeOutline();
    }

    @Test
    public void tv_outlinesAreWhole_andManyPcsScrollBetweenTheMargins() {
        assertOutlinesAreWhole(48);
    }

    @Test
    @Config(qualifiers = UPRIGHT)
    public void phoneUpright_outlinesAreWhole() {
        assertOutlinesAreWhole(16);
    }

    @Test
    @Config(qualifiers = SIDEWAYS)
    public void phoneSideways_outlinesAreWhole() {
        assertOutlinesAreWhole(16);
    }

    /** As in the picture: 35 dp high, and 16 dp between the two lines. */
    @Test
    public void tv_pillsKeepTheirDistance() {
        open(1);
        View settings = home.activity.findViewById(R.id.settingsButton), add = home.activity.findViewById(R.id.manuallyAddPc);
        assertEquals(35 * DP, settings.getHeight());
        assertEquals(35 * DP, add.getHeight());
        assertEquals(27 * DP, place(settings)[1]);
        assertEquals(16 * DP, place(add)[1] - place(settings)[1] - settings.getHeight());
    }

    private void assertPillsForFingers() {
        open(1);
        View settings = home.activity.findViewById(R.id.settingsButton), add = home.activity.findViewById(R.id.manuallyAddPc);
        assertTrue(settings.getHeight() >= 48 * DP && add.getHeight() >= 48 * DP);
        // An outline takes 6 dp
        assertTrue(place(add)[1] - place(settings)[1] - settings.getHeight() >= 12 * DP);
    }

    @Test
    @Config(qualifiers = UPRIGHT)
    public void phoneUpright_pillsKeepTheirDistance() {
        assertPillsForFingers();
    }

    @Test
    @Config(qualifiers = SIDEWAYS)
    public void phoneSideways_pillsKeepTheirDistance() {
        assertPillsForFingers();
    }

    @Test
    @Config(qualifiers = "it-" + UPRIGHT)
    public void phoneUpright_noButtonIsCutInItalian() {
        open(1);
        for (int id : PILLS) {
            TextView pill = home.activity.findViewById(id);
            String text = pill.getText().toString();
            int last = pill.getLineCount() - 1;
            assertEquals(text, 0, pill.getLayout().getEllipsisCount(last));
            assertEquals(text, text.length(), pill.getLayout().getLineEnd(last));
            assertTrue(text, pill.getLayout().getHeight() <= pill.getHeight() - pill.getPaddingTop() - pill.getPaddingBottom());
        }
    }

    private void openInItalian(float font, String profile) {
        RuntimeEnvironment.setFontScale(font);
        if (profile != null) {
            SettingsProfile active = new SettingsProfile(UUID.randomUUID(), profile, 1, 1, new HashMap<>());
            ProfilesManager.getInstance().add(active);
            ProfilesManager.getInstance().setActive(active.getUuid());
        }
        open(1);
    }

    /** The two lines with buttons, with the page at its top. */
    private void assertButtonsFit(int... mayEnd) {
        home.activity.findViewById(R.id.profilesButton).requestFocus();
        settle();
        Fit.check("top", home.activity.findViewById(R.id.op_home_top), mayEnd);
        View line = (View) home.activity.findViewById(R.id.manuallyAddPc).getParent();
        Fit.check("consoles", line, mayEnd);
        assertTrue("Consoles: " + line.getHeight(), line.getHeight() <= 200 * DP);
    }

    @Test
    @Config(qualifiers = "it-" + UPRIGHT)
    public void phoneUpright_largeText_theProfilesWholeNameIsThere() {
        openInItalian(1.3f, null);
        assertEquals("Profilo: Predefinito", home.text(R.id.profilesButton));
        assertButtonsFit();
        for (int id : PILLS) {
            home.activity.findViewById(id).requestFocus();
            settle();
            assertWholeOutline();
        }
    }

    @Test
    @Config(qualifiers = "it-" + UPRIGHT)
    public void phoneUpright_largestText_everyButtonIsWhole() {
        openInItalian(2, null);
        assertButtonsFit();
    }

    @Test
    @Config(qualifiers = "it-" + UPRIGHT)
    public void phoneUpright_largestText_aLongProfileNameEndsInDots_andPushesNothingOut() {
        openInItalian(2, Fit.LONG_NAME);
        assertButtonsFit(R.id.profilesButton);
        TextView profile = home.activity.findViewById(R.id.profilesButton);
        assertEquals(2, profile.getLineCount());
        assertTrue(profile.getLayout().getEllipsisCount(1) > 0);
        assertTrue(profile.getLayout().getHeight() <= profile.getHeight() - profile.getPaddingTop() - profile.getPaddingBottom());
    }

    @Test
    @Config(qualifiers = "it-" + UPRIGHT)
    public void phoneUpright_normalText_theButtonsShareALine() {
        openInItalian(1, null);
        View profile = home.activity.findViewById(R.id.profilesButton), settings = home.activity.findViewById(R.id.settingsButton);
        assertEquals(place(profile)[1], place(settings)[1]);
        assertEquals(profile.getHeight(), settings.getHeight());
        assertEquals(328 * DP, place(settings)[0] + settings.getWidth() - place(profile)[0]);
    }

    /** With the profile on a line of its own. */
    @Test
    @Config(qualifiers = "it-" + UPRIGHT)
    public void phoneUpright_largeText_arrowsReachEveryButton() {
        openInItalian(1.3f, null);
        View profile = home.activity.findViewById(R.id.profilesButton), help = home.activity.findViewById(R.id.helpButton),
                settings = home.activity.findViewById(R.id.settingsButton), add = home.activity.findViewById(R.id.manuallyAddPc);
        assertEquals(place(profile)[0], place(help)[0]);
        profile.requestFocus();
        View[] path = {help, settings, add, settings, help, profile};
        int[] keys = {KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP};
        for (int i = 0; i < path.length; i++) {
            home.press(keys[i]);
            assertSame("Step " + i + ": " + home.focused(), path[i], home.focus());
        }
    }

    /** Some boxes have a TV's features and yet say they are no TV. */
    @Test
    @Config(qualifiers = BOX)
    public void boxThatIsNotInTvMode_looksLikeATv() {
        shadowOf(home.app.getPackageManager()).setSystemFeature(PackageManager.FEATURE_LEANBACK, true);
        open(4);
        assertEquals(48 * DP, place(home.activity.findViewById(R.id.op_home_logo))[0]);
        assertEquals(27 * DP, place(home.activity.findViewById(R.id.settingsButton))[1]);
        assertEquals(6, home.page().columns());
        assertEquals(48 * DP, place(home.card(0))[0]);
        assertEquals((960 - 48) * DP, place(home.card(2))[0] + home.card(2).getWidth(), 3);

        home.press(KeyEvent.KEYCODE_MENU);
        ViewGroup outside = dialog().findViewById(R.id.op_sheet_outside);
        assertEquals(27 * DP, outside.getHeight() - outside.getChildAt(0).getBottom());
    }

    @Test
    @Config(qualifiers = BOX)
    public void deviceOfThatSizeWithoutATvsFeatures_keepsItsOwnMargins() {
        open(1);
        assertEquals(16 * DP, place(home.activity.findViewById(R.id.op_home_logo))[0]);
    }
}
