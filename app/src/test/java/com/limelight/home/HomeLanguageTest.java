package com.limelight.home;

import static com.limelight.home.HomeBench.games;
import static com.limelight.home.HomeBench.pc;
import static com.limelight.home.HomeBench.settle;
import static com.limelight.home.HomeBench.sheetItems;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.os.Binder;
import android.os.IBinder;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.KeyEvent;

import androidx.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;

import com.limelight.AndroidResources;
import com.limelight.PcView;
import com.limelight.R;
import com.limelight.ReleaseMocks;
import com.limelight.TestLogSuppressor;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.utils.UiHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.util.Locale;

/**
 * The app in Italian on an English device. Android gives an activity new resources, or fills those it has again, without
 * a word to the activity if nothing changed that it was told before. These tests make Android's own classes do that.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, qualifiers = "w960dp-h540dp-television-xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class HomeLanguageTest {
    @Rule
    public final ReleaseMocks releaseMocks = new ReleaseMocks();

    private HomeBench home;
    private ComputerDetails pc;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false);
        home = new HomeBench();
        PreferenceManager.getDefaultSharedPreferences(home.app).edit().putString("list_languages", "it").commit();
        pc = home.save(pc("a", "Studio PC"));
        pc.rawAppList = games("Desktop");
    }

    @After
    public void tearDown() {
        if (home.controller != null && !home.activity.isDestroyed()) {
            home.controller.pause().stop().destroy();
        }
    }

    private void assertNewTextsAreItalian() {
        assertEquals("Avvia", home.activity.getString(R.string.home_start));
        pc.pairState = PairState.NOT_PAIRED;
        home.report(pc);
        assertEquals("Da associare: selezionala.", home.cardText(0));
        assertEquals("Su Studio PC", home.text(R.id.op_home_games_title));
        home.press(KeyEvent.KEYCODE_MENU);
        assertTrue(sheetItems().toString(), sheetItems().contains("Dettagli"));
        assertFalse(sheetItems().toString(), sheetItems().contains("Details"));
    }

    /**
     * What a new window's first layout does if it differs in anything from what the activity was launched with, as after
     * a change of the display's size: see ActivityThread.performActivityConfigurationChanged(). Robolectric's activities
     * have no resources of their own, so this has some made by Android.
     */
    @Test
    public void androidGivesAnActivityOtherResources_onlyAnOverrideKeepsTheLanguage() throws Exception {
        Binder token = new Binder();
        Object thread = ReflectionHelpers.callStaticMethod(Class.forName("android.app.ActivityThread"), "currentActivityThread");
        Context base = ReflectionHelpers.callStaticMethod(Class.forName("android.app.ContextImpl"), "createActivityContext",
                ClassParameter.from(Class.forName("android.app.ActivityThread"), thread),
                ClassParameter.from(Class.forName("android.app.LoadedApk"), ReflectionHelpers.getField(home.app, "mLoadedApk")),
                ClassParameter.from(ActivityInfo.class, home.app.getPackageManager().getActivityInfo(new ComponentName(home.app, PcView.class), 0)),
                ClassParameter.from(IBinder.class, token),
                ClassParameter.from(int.class, Display.DEFAULT_DISPLAY),
                ClassParameter.from(Configuration.class, window(320)));
        ContextThemeWrapper overridden = new ContextThemeWrapper(base, R.style.Theme_Opossum), inPlace = new ContextThemeWrapper(base, R.style.Theme_Opossum);
        overridden.applyOverrideConfiguration(UiHelper.languageOverride(base));
        Configuration italian = new Configuration(inPlace.getResources().getConfiguration());
        italian.setLocale(new Locale("it"));
        inPlace.getResources().updateConfiguration(italian, null);
        assertEquals("Avvia", overridden.getString(R.string.home_start));
        assertEquals("Avvia", inPlace.getString(R.string.home_start));

        ReflectionHelpers.callInstanceMethod(AndroidResources.manager(), "updateResourcesForActivity",
                ClassParameter.from(IBinder.class, token), ClassParameter.from(Configuration.class, window(330)),
                ClassParameter.from(int.class, Display.DEFAULT_DISPLAY));
        assertEquals("Avvia", overridden.getString(R.string.home_start));
        assertEquals("This is what went wrong before", "Start", inPlace.getString(R.string.home_start));
    }

    private static Configuration window(int density) {
        Configuration window = new Configuration();
        window.fontScale = 0;
        window.densityDpi = density;
        return window;
    }

    /** ActivityThread adds an activity's own override to every new configuration. */
    @Test
    public void homeOverridesItsLanguage() {
        home.open();
        assertEquals("it", AndroidResources.ownOverride(home.activity).getLocales().get(0).getLanguage());
    }

    private void deviceIsNow(Configuration device, boolean told) throws Exception {
        AndroidResources.deviceIsNow(device, told ? home.activity : null);
        settle();
    }

    @Test
    public void androidFillsAllResourcesAgain_theAppKeepsItsLanguage() throws Exception {
        Configuration device = new Configuration(home.app.getResources().getConfiguration());
        home.open();
        deviceIsNow(device, false);
        assertNewTextsAreItalian();
    }

    @Test
    public void screenTurns_theAppKeepsItsLanguage() throws Exception {
        Configuration turned = new Configuration(home.app.getResources().getConfiguration());
        home.open();
        turned.orientation = Configuration.ORIENTATION_PORTRAIT;
        turned.screenWidthDp = 540;
        turned.screenHeightDp = 960;
        deviceIsNow(turned, true);
        assertEquals(Configuration.ORIENTATION_PORTRAIT, home.activity.getResources().getConfiguration().orientation);
        assertFalse(home.activity.isChangingConfigurations());
        assertNewTextsAreItalian();
    }

    @Test
    public void onlyTheLanguageIsTheApps() {
        RuntimeEnvironment.setFontScale(1.3f);
        home.open();
        Configuration ours = home.activity.getResources().getConfiguration(), device = home.app.getResources().getConfiguration();
        assertEquals("it", ours.getLocales().get(0).getLanguage());
        assertEquals("en", device.getLocales().get(0).getLanguage());
        assertEquals(1.3f, ours.fontScale, 0.001f);
        assertEquals(device.densityDpi, ours.densityDpi);
        assertEquals(device.screenWidthDp, ours.screenWidthDp);
        assertEquals(device.uiMode, ours.uiMode);
    }
}
