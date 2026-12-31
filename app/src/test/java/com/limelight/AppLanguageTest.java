package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.hardware.usb.UsbConstants;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.os.LocaleList;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.limelight.binding.audio.MicrophoneCaptureManager;
import com.limelight.binding.input.driver.UsbDriverService;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.StreamSettings;
import com.limelight.profiles.ProfilesManager;
import com.limelight.profiles.SettingsProfile;
import com.limelight.utils.ExternalDisplayControlActivity;
import com.limelight.utils.UiHelper;

import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The app in Italian on an English device: every screen and what isn't a screen. And one look, and one kind of message. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
public class AppLanguageTest {
    private final Application app = ApplicationProvider.getApplicationContext();

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        appIsIn("it");
        ShadowToast.reset();
    }

    @After
    public void tearDown() {
        ProfilesManager.getInstance().setActive(null);
        ExternalDisplayControlActivity.instance = null;
        Game.instance = null;
    }

    private void appIsIn(String language) {
        PreferenceManager.getDefaultSharedPreferences(app).edit().putString("list_languages", language).commit();
    }

    /** Ours, with those that are switched off at first. The libraries bring some too. */
    private List<ActivityInfo> activities() throws Exception {
        List<ActivityInfo> ours = new ArrayList<>();
        for (ActivityInfo activity : app.getPackageManager().getPackageInfo(app.getPackageName(),
                PackageManager.GET_ACTIVITIES | PackageManager.MATCH_DISABLED_COMPONENTS).activities) {
            if (activity.name.startsWith("com.limelight.")) {
                ours.add(activity);
            }
        }
        assertTrue(ours.size() + " activities", ours.size() >= 11);
        return ours;
    }

    /** Made, and not started. */
    @SuppressWarnings("unchecked")
    private Activity make(ActivityInfo info) throws Exception {
        return Robolectric.buildActivity((Class<? extends Activity>) Class.forName(info.name)).get();
    }

    private static String start(Context context) {
        return context.getString(R.string.home_start);
    }

    @Test
    public void everyActivity_hasTheAppsLanguage_andKeepsItWhenAndroidFillsItsResourcesAgain() throws Exception {
        Configuration device = new Configuration(app.getResources().getConfiguration());
        for (ActivityInfo info : activities()) {
            Activity activity = make(info);
            assertEquals(info.name, "Avvia", start(activity));
            Configuration own = AndroidResources.ownOverride(activity);
            assertNotNull(info.name, own);
            assertEquals(info.name, "it", own.getLocales().get(0).getLanguage());
            assertEquals("The user's text size: " + info.name, 0, own.fontScale, 0);
            AndroidResources.deviceIsNow(device, null);
            assertEquals(info.name, "Avvia", start(activity));
        }
        assertEquals("Start", start(app));
    }

    @Test
    public void everyActivity_takesTheLanguageOfTheActiveProfile() throws Exception {
        appIsIn("default");
        SettingsProfile profile = new SettingsProfile(UUID.randomUUID(), "Salotto", 1, 1, Collections.singletonMap("list_languages", "it"));
        ProfilesManager.getInstance().add(profile);
        ProfilesManager.getInstance().setActive(profile.getUuid());
        try {
            for (ActivityInfo info : activities()) {
                assertEquals(info.name, "Avvia", start(make(info)));
            }
            assertEquals("Avvia", start(UiHelper.inAppLanguage(app)));
        } finally {
            ProfilesManager.getInstance().delete(profile.getUuid());
        }
    }

    @Test
    public void everyActivity_hasOneOfOurThemes() throws Exception {
        assertEquals(R.style.Theme_Opossum, app.getApplicationInfo().theme);
        for (ActivityInfo info : activities()) {
            String theme = app.getResources().getResourceName(info.getThemeResource());
            assertTrue(info.name + ": " + theme, theme.matches(Pattern.quote(app.getPackageName()) + ":style/(Theme\\.Opossum(\\..+)?|StreamTheme)"));
        }
    }

    /** The system reads a label from the manifest in the device's language; screen readers say it. */
    @Test
    public void titles_areInTheAppsLanguage() {
        assertEquals("Impostazioni", Robolectric.buildActivity(StreamSettings.class).create().get().getTitle().toString());
        assertEquals("Aggiungi una console", Robolectric.buildActivity(AddComputerManually.class).create().get().getTitle().toString());
    }

    // "Default" is the device's language

    private static final Class<?>[] STAYING = {Game.class, ShortcutTrampoline.class, ExternalDisplayControlActivity.class};

    /** These handle a change of the language themselves, so Android doesn't make them again. All others it does. */
    @Test
    public void onlyTheStreamsScreensStayWhenTheLanguageChanges() throws Exception {
        List<String> staying = new ArrayList<>(), expected = new ArrayList<>();
        for (Class<?> screen : STAYING) {
            expected.add(screen.getName());
        }
        for (ActivityInfo info : activities()) {
            if ((info.configChanges & ActivityInfo.CONFIG_LOCALE) != 0) {
                staying.add(info.name);
            }
        }
        Collections.sort(staying);
        Collections.sort(expected);
        assertEquals(expected, staying);
    }

    private void deviceLanguageChanges_theStreamsScreensFollow() throws Exception {
        appIsIn("default");
        for (Class<?> screen : STAYING) {
            Locale.setDefault(Locale.ENGLISH);
            AndroidResources.deviceIsNow(device("en"), null);
            @SuppressWarnings("unchecked")
            Activity activity = Robolectric.buildActivity((Class<? extends Activity>) screen).get();
            if (activity instanceof Game) {
                ReflectionHelpers.setField(activity, "prefConfig", com.limelight.preferences.PreferenceConfiguration.readPreferences(app));
                ReflectionHelpers.setField(activity, "controllerHandler", mock(com.limelight.binding.input.ControllerHandler.class));
                ReflectionHelpers.setField(activity, "floatingMenuButton", new ImageButton(activity));
                ReflectionHelpers.setField(activity, "performanceOverlayView", new TextView(activity));
                ReflectionHelpers.setField(activity, "notificationOverlayView", new TextView(activity));
            }
            assertEquals(screen.getName(), "Start", start(activity));
            AndroidResources.deviceIsNow(device("it"), activity);
            assertEquals(screen.getName(), "Avvia", start(activity));
            assertFalse(activity.isChangingConfigurations());
        }
        AndroidResources.deviceIsNow(device("en"), null);
    }

    private Configuration device(String language) {
        Configuration device = new Configuration(app.getResources().getConfiguration());
        device.setLocale(new Locale(language));
        android.content.res.Resources.getSystem().updateConfiguration(device, null);
        return device;
    }

    @Test
    public void deviceLanguageChanges_theStreamsScreensFollow_android13() throws Exception {
        deviceLanguageChanges_theStreamsScreensFollow();
    }

    @Test
    @Config(sdk = 30)
    public void deviceLanguageChanges_theStreamsScreensFollow_android11() throws Exception {
        deviceLanguageChanges_theStreamsScreensFollow();
    }

    /** Android 13 lets the user pick a language for one app. "Default" here means the device's all the same. */
    @Test
    public void languagePickedForTheAppInAndroidsSettings_isNotUsed() {
        appIsIn("default");
        app.getSystemService(android.app.LocaleManager.class).setApplicationLocales(new LocaleList(Locale.ITALIAN));
        assertEquals("Start", start(Robolectric.buildActivity(HelpActivity.class).get()));
        appIsIn("it");
        app.getSystemService(android.app.LocaleManager.class).setApplicationLocales(new LocaleList(Locale.GERMAN));
        assertEquals("Avvia", start(Robolectric.buildActivity(HelpActivity.class).get()));
    }

    // What isn't a screen

    @Test
    public void usbService_saysThatUsbIsForbidden_inTheAppsLanguage() {
        UsbDriverService service = Robolectric.setupService(UsbDriverService.class);
        UsbManager usb = mock(UsbManager.class);
        doThrow(new SecurityException()).when(usb).requestPermission(any(UsbDevice.class), any());
        ReflectionHelpers.setField(service, "usbManager", usb);
        ReflectionHelpers.setField(service, "prefConfig", com.limelight.preferences.PreferenceConfiguration.readPreferences(app));
        UsbInterface xbox = mock(UsbInterface.class);
        org.mockito.Mockito.when(xbox.getInterfaceClass()).thenReturn(UsbConstants.USB_CLASS_VENDOR_SPEC);
        org.mockito.Mockito.when(xbox.getInterfaceSubclass()).thenReturn(71);
        org.mockito.Mockito.when(xbox.getInterfaceProtocol()).thenReturn(208);
        UsbDevice device = mock(UsbDevice.class);
        org.mockito.Mockito.when(device.getVendorId()).thenReturn(0x045e);
        org.mockito.Mockito.when(device.getInterfaceCount()).thenReturn(1);
        org.mockito.Mockito.when(device.getInterface(0)).thenReturn(xbox);
        ReflectionHelpers.callInstanceMethod(service, "handleUsbDeviceState", ClassParameter.from(UsbDevice.class, device));
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(UiHelper.inAppLanguage(app).getString(R.string.error_usb_prohibited), ShadowToast.getTextOfLatestToast());
        assertTrue(ShadowToast.getTextOfLatestToast(), ShadowToast.getTextOfLatestToast().startsWith("L\u2019amministratore del dispositivo"));
    }

    @Test
    public void textsOfTheMicrophone_areReadInTheAppsLanguage() {
        Context texts = ReflectionHelpers.getField(new MicrophoneCaptureManager(app), "texts");
        assertEquals("Avvia", start(texts));
    }

    @Test
    public void inAppLanguage_changesNothingElse() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f);
        Configuration ours = UiHelper.inAppLanguage(app).getResources().getConfiguration(), device = app.getResources().getConfiguration();
        assertEquals("it", ours.getLocales().get(0).getLanguage());
        assertEquals(1.3f, ours.fontScale, 0.001f);
        assertEquals(device.densityDpi, ours.densityDpi);
        assertEquals(device.uiMode, ours.uiMode);
    }

    // Short messages

    @Test
    public void onlyShortMessageMakesToasts() throws Exception {
        Pattern toast = Pattern.compile("Toast\\s*\\.\\s*makeText|new\\s+Toast\\s*\\(|import android\\.widget\\.Toast;");
        List<String> found = new ArrayList<>();
        for (String folder : new String[]{"src/main/java", "src/root/java"}) {
            try (Stream<Path> files = Files.walk(Paths.get(folder))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList())) {
                    if (toast.matcher(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).find()) {
                        found.add(file.getFileName().toString());
                    }
                }
            }
        }
        assertEquals(Collections.singletonList("ShortMessage.java"), found);
    }
}
