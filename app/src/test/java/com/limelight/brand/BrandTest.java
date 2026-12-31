package com.limelight.brand;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.util.TypedValue;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.R;
import com.limelight.TestLogSuppressor;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.utils.ShortcutHelper;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The launcher, the TV and the system show Opossum Play, and nothing of the apps it comes from. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = {33}, qualifiers = "xhdpi", shadows = {com.limelight.shadows.ShadowMoonBridge.class,
        com.limelight.shadows.ShadowGameManager.class})
public class BrandTest {
    private static final Path RES = Paths.get("src/main/res");
    private static final Pattern OLD_NAME = Pattern.compile("(?i)pheme|artemis|moonlight");
    private static final int PLUM = 0xFF3B1F3A;
    private static final int AMBER = 0xFFF2A33A;
    private static final int CREAM = 0xFFFBF4E9;
    private static final String[] DENSITIES = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
    private static final double[] SCALES = {1, 1.5, 2, 3, 4};

    private Context context;
    private Resources res;

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        res = context.getResources();
    }

    @Test
    public void everyBuildType_isCalledOpossumPlay() throws IOException {
        Matcher m = Pattern.compile("resValue \"string\", \"(app_label\\w*)\", \"([^\"]*)\"").matcher(read(Paths.get("build.gradle")));
        int labels = 0;
        while (m.find()) {
            assertEquals(m.group(1), m.group(1).equals("app_label_root") ? "Opossum Play (Root)" : "Opossum Play", m.group(2));
            labels++;
        }
        assertEquals(6, labels);
    }

    @Test
    public void app_hasItsNameIconAndBanner() {
        ApplicationInfo app = context.getApplicationInfo();
        assertEquals("Opossum Play", context.getPackageManager().getApplicationLabel(app).toString());
        assertEquals(R.mipmap.ic_launcher, app.icon);
        assertEquals(R.drawable.atv_banner, app.banner);
    }

    @Test
    public void screensAndServices_haveTranslatableNames() throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(),
                PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | PackageManager.MATCH_DISABLED_COMPONENTS);
        for (ActivityInfo activity : info.activities) {
            if (activity.name.startsWith("com.limelight")) assertName(activity.name, activity.labelRes, activity.nonLocalizedLabel);
        }
        for (ServiceInfo service : info.services) {
            if (service.name.startsWith("com.limelight")) assertName(service.name, service.labelRes, service.nonLocalizedLabel);
        }
        assertFalse("a name is written in the manifest",
                Pattern.compile("android:label=\"(?!@string/)").matcher(read(Paths.get("src/main/AndroidManifest.xml"))).find());
    }

    private void assertName(String component, int label, CharSequence literal) {
        assertTrue(component, literal == null);
        if (label != 0) assertFalse(component, OLD_NAME.matcher(res.getString(label)).find());
    }

    @Test
    public void oldArt_isGone() throws IOException {
        for (String name : new String[]{"ic_lime_layer", "app_icon", "ouya_icon"}) {
            assertEquals(name, 0, res.getIdentifier(name, "drawable", context.getPackageName()));
        }
        assertEquals(0, res.getIdentifier("ic_pc_scut_background", "color", context.getPackageName()));
        assertFalse(Files.exists(Paths.get("../store-assets/lime_layer.svg")));
        // The deep violet of Pheme's icon, and its wheel
        for (Path file : files(".xml")) {
            String text = read(file);
            assertFalse(file.toString(), text.toUpperCase().contains("#2B1D52"));
            assertFalse(file.toString(), file.getFileName().toString().startsWith("ic_launcher") && OLD_NAME.matcher(text).find());
        }
    }

    @Test
    public void adaptiveIcon_isTheMarkOnPlum_insideTheSafeCircle() {
        AdaptiveIconDrawable icon = (AdaptiveIconDrawable) context.getDrawable(R.mipmap.ic_launcher);
        assertEquals(PLUM, draw(icon.getBackground(), 432, 432).getPixel(0, 0));
        assertShows(draw(icon.getForeground(), 432, 432), AMBER, CREAM);
        assertInSafeCircle(icon.getForeground());
        assertInSafeCircle(icon.getMonochrome());
    }

    @Test
    @Config(qualifiers = "mdpi")
    public void adaptiveIcon_smallBuild_isInsideTheSafeCircle() {
        assertInSafeCircle(((AdaptiveIconDrawable) context.getDrawable(R.mipmap.ic_launcher)).getForeground());
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    public void adaptiveIcon_fullBuild_isInsideTheSafeCircle() {
        assertInSafeCircle(((AdaptiveIconDrawable) context.getDrawable(R.mipmap.ic_launcher)).getForeground());
    }

    /** Which build of the mark Android really picks: small up to 48 px, "64" below 128 px, full from there. */
    @Test
    public void adaptiveIcon_picksTheBuildForItsSize() throws IOException {
        int[] densities = {120, 160, 213, 240, 320, 480, 640};
        String[] builds = {"small", "small", "64", "64", "64", "full", "full"};
        for (int i = 0; i < densities.length; i++) {
            TypedValue value = new TypedValue();
            res.getValueForDensity(R.drawable.ic_launcher_foreground, densities[i], value, true);
            String folder = value.string.toString().replaceAll(".*/(drawable[^/]*?)(-v\\d+)?/.*", "$1");
            String source = read(RES.resolve(folder + "/ic_launcher_foreground.xml"));
            assertTrue(densities[i] + " dpi gets " + folder, source.contains("The mark, " + builds[i] + " build"));
        }
    }

    /** Launchers may cut everything outside a circle of 66 of the icon's 108 dp. */
    private static void assertInSafeCircle(Drawable layer) {
        assertNotNull(layer);
        Bitmap bitmap = draw(layer, 432, 432);
        double farthest = 0;
        for (int y = 0; y < 432; y++) {
            for (int x = 0; x < 432; x++) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 32) {
                    farthest = Math.max(farthest, Math.hypot(x + 0.5 - 216, y + 0.5 - 216));
                }
            }
        }
        assertTrue("reaches " + farthest / 4 + " dp", farthest <= 33 * 4 + 1);
        assertTrue("only " + farthest / 4 + " dp", farthest > 28 * 4);
    }

    @Test
    public void oneColourLayers_haveOneColour() throws IOException {
        for (String density : DENSITIES) {
            for (String name : new String[]{"ic_launcher_monochrome", "ic_stat_opossum"}) {
                Bitmap bitmap = decode(RES.resolve("drawable-" + density + "/" + name + ".png"));
                int solid = 0, clear = 0;
                for (int y = 0; y < bitmap.getHeight(); y++) {
                    for (int x = 0; x < bitmap.getWidth(); x++) {
                        int pixel = bitmap.getPixel(x, y);
                        if (Color.alpha(pixel) == 0) clear++;
                        else if (Color.alpha(pixel) == 255) {
                            assertEquals(Color.WHITE, pixel);
                            solid++;
                        }
                    }
                }
                assertTrue(name + " " + density, solid > 0 && clear > 0);
            }
        }
    }

    @Test
    public void olderAndroid_getsPlumIconsInEverySize() throws IOException {
        for (int i = 0; i < DENSITIES.length; i++) {
            int size = (int) (48 * SCALES[i]);
            for (String name : new String[]{"ic_launcher", "ic_pc_scut"}) {
                Bitmap icon = decode(RES.resolve("mipmap-" + DENSITIES[i] + "/" + name + ".png"));
                assertEquals(size, icon.getWidth());
                assertEquals(size, icon.getHeight());
                assertEquals(name + " " + DENSITIES[i], PLUM, icon.getPixel(size / 2, 1));
                assertEquals(Color.TRANSPARENT, icon.getPixel(0, 0));
            }
        }
    }

    @Test
    public void banner_fillsTheTvCard() throws IOException {
        Bitmap banner = decode(RES.resolve("drawable-xhdpi/atv_banner.png"));
        assertEquals(640, banner.getWidth());
        assertEquals(360, banner.getHeight());
        assertShows(banner, AMBER, CREAM);
        for (int x : new int[]{0, 639}) {
            for (int y : new int[]{0, 359}) assertEquals(PLUM, banner.getPixel(x, y));
        }
        assertEquals(320 * 2, context.getDrawable(R.drawable.atv_banner).getIntrinsicWidth());
    }

    @Test
    public void tvChannelLogo_isTheMarkOnPlum() {
        Bitmap logo = draw(context.getDrawable(R.drawable.ic_channel), 160, 160);
        assertEquals(PLUM, logo.getPixel(0, 0));
        assertShows(logo, AMBER, CREAM);
    }

    @Test
    public void pcShortcut_isAScreenOnPlum() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";
        new ShortcutHelper(activity).createPcShortcut(pc, true, false);

        ShortcutInfo shortcut = activity.getSystemService(ShortcutManager.class).getDynamicShortcuts().get(0);
        Icon icon = ReflectionHelpers.callInstanceMethod(shortcut, "getIcon");
        assertEquals(R.mipmap.ic_pc_scut, icon.getResId());
        AdaptiveIconDrawable drawable = (AdaptiveIconDrawable) context.getDrawable(icon.getResId());
        assertEquals(PLUM, draw(drawable.getBackground(), 432, 432).getPixel(0, 0));
        assertShows(draw(drawable.getForeground(), 432, 432), CREAM);
        assertInSafeCircleOnly(drawable.getForeground());
    }

    private static void assertInSafeCircleOnly(Drawable layer) {
        Bitmap bitmap = draw(layer, 432, 432);
        for (int y = 0; y < 432; y++) {
            for (int x = 0; x < 432; x++) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 32) assertTrue(Math.hypot(x + 0.5 - 216, y + 0.5 - 216) <= 33 * 4 + 1);
            }
        }
    }

    @Test
    public void exportedLauncherFile_namesThisApp() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        ComputerDetails pc = new ComputerDetails();
        pc.uuid = "a";
        pc.name = "Living-room PC";
        new ShortcutHelper(activity).exportLauncherFile(pc,
                new com.limelight.nvstream.http.NvApp("Desktop", "b", 1, false));
        String[] lines = ShortcutHelper.artFileContentToExport.split("\n");
        assertEquals("# Opossum Play app entry", lines[0]);
        assertEquals("# Generated by Opossum Play for Android", lines[1]);
        assertTrue(shadowOf(activity).getNextStartedActivity() != null);
        ShortcutHelper.artFileContentToExport = null;
    }

    private static void assertShows(Bitmap bitmap, int... colours) {
        for (int colour : colours) {
            int count = 0;
            for (int y = 0; y < bitmap.getHeight(); y++) {
                for (int x = 0; x < bitmap.getWidth(); x++) {
                    if (bitmap.getPixel(x, y) == colour) count++;
                }
            }
            assertTrue("no " + Integer.toHexString(colour), count > bitmap.getWidth() * bitmap.getHeight() / 500);
        }
    }

    private static Bitmap draw(Drawable drawable, int width, int height) {
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, width, height);
        drawable.draw(new Canvas(bitmap));
        return bitmap;
    }

    private static Bitmap decode(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        assertNotNull(file.toString(), bitmap);
        return bitmap;
    }

    private static List<Path> files(String ending) throws IOException {
        try (Stream<Path> files = Files.walk(RES)) {
            return files.filter(f -> f.toString().endsWith(ending)).collect(Collectors.toList());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
