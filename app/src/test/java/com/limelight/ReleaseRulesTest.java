package com.limelight;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The published app is shrunk. The shrinker can't see a class or member that is only reached by
 * name (reflection, Gson, JNI, a security provider), so each one needs a rule in
 * proguard-rules.pro. Without it nothing fails while building: the feature just stops working.
 *
 * Classes named in layouts, preference screens and the manifest are not listed here: the build
 * generates their rules.
 */
public class ReleaseRulesTest {
    private static final Path RULES = Paths.get("proguard-rules.pro");
    private static final Path SOURCES = Paths.get("src/main/java");

    /** Rules that keep a class with all its members, as patterns over the binary class name. */
    private static final List<Pattern> keptWhole = new ArrayList<>();

    @BeforeClass
    public static void readRules() throws IOException {
        keptWhole.clear();
        Matcher m = Pattern.compile("(?m)^\\s*-keep\\s+class\\s+(\\S+)\\s*\\{\\s*\\*;\\s*\\}")
                .matcher(read(RULES));
        while (m.find()) {
            keptWhole.add(toRegex(m.group(1)));
        }
        assertFalse("no keep rules read from " + RULES.toAbsolutePath(), keptWhole.isEmpty());
    }

    @Test
    public void publishedBuildIsNotDebuggable() {
        assertFalse("the build type that gets published must have debuggable false", BuildConfig.DEBUG);
    }

    @Test
    public void classesReachedByNameAreKept() {
        assertAllKept(List.of(
                // Game reads forceTightThresholds with getDeclaredField
                "com.limelight.preferences.PreferenceConfiguration",
                // custom keys and keyboard layouts look up VK_* fields by the name in the file
                "com.limelight.utils.KeyMapper",
                // files read and written with Gson
                "com.limelight.utils.KeyConfigHelper$ShortcutFile",
                "com.limelight.utils.KeyConfigHelper$Shortcut",
                "com.limelight.profiles.ProfilesManager$ProfilesData",
                "com.limelight.profiles.SettingsProfile",
                // called from C, or with native methods bound by name
                "com.limelight.nvstream.jni.MoonBridge",
                "com.limelight.binding.audio.usb.UsbAudioNative",
                // the system creates these again by name when it restores a screen
                "com.limelight.preferences.SettingsFragment",
                "com.limelight.preferences.TextInputDialog",
                "com.limelight.EditProfileActivity$ProfilePreferenceFragment"));
    }

    @Test
    public void librariesReachedByNameAreKept() {
        assertAllKept(List.of(
                // AndroidCryptoProvider asks the provider for "X.509", "RSA" and "SHA256withRSA".
                // It loads the certificate that every paired PC knows.
                "org.bouncycastle.jcajce.provider.asymmetric.X509$Mappings",
                "org.bouncycastle.jcajce.provider.asymmetric.x509.CertificateFactory",
                "org.bouncycastle.jcajce.provider.asymmetric.RSA$Mappings",
                "org.bouncycastle.jcajce.provider.asymmetric.rsa.KeyFactorySpi",
                "org.bouncycastle.jcajce.provider.asymmetric.rsa.KeyPairGeneratorSpi",
                "org.bouncycastle.jcajce.provider.asymmetric.rsa.DigestSignatureSpi$SHA256",
                "org.bouncycastle.jcajce.provider.digest.SHA256$Mappings",
                // 3D mode, called from C
                "org.tensorflow.lite.gpu.GpuDelegateFactory",
                "org.opencv.core.CvException",
                "org.opencv.core.MatOfInt"));
    }

    /** Catches a new use of reflection, Gson or JNI that comes without a rule. */
    @Test
    public void sourcesReachNoOwnClassByNameWithoutARule() throws IOException {
        Pattern[] uses = {
                Pattern.compile("\\b(\\w+(?:\\.\\w+)*)\\.class\\.getDeclared(?:Field|Method|Constructor)"),
                Pattern.compile("fromJson\\([^;]*?\\b(\\w+(?:\\.\\w+)*)\\.class\\s*\\)"),
                Pattern.compile("new TypeToken<(\\w+)>"),
        };
        Pattern forName = Pattern.compile("(?:forName|loadClass)\\(\\s*\"(com\\.limelight\\.[\\w.$]+)\"");
        Pattern nativeMethod = Pattern.compile("(?m)^\\s*(?:\\w+\\s+)*native\\s+[\\w\\[\\]]+\\s+\\w+\\(");

        Set<String> found = new TreeSet<>();
        for (Path file : sources()) {
            String text = read(file);
            String self = SOURCES.relativize(file).toString()
                    .replace('\\', '/').replace('/', '.').replaceAll("\\.java$", "");
            for (Pattern use : uses) {
                Matcher m = use.matcher(text);
                while (m.find()) {
                    String name = ownClass(m.group(1), text, self);
                    if (name != null) {
                        found.add(name);
                    }
                }
            }
            Matcher m = forName.matcher(text);
            while (m.find()) {
                found.add(m.group(1));
            }
            if (nativeMethod.matcher(text).find()) {
                found.add(self);
            }
        }

        // If the patterns stop matching the code, this test would pass without checking anything
        assertTrue("found only " + found, found.containsAll(List.of(
                "com.limelight.utils.KeyMapper",
                "com.limelight.utils.KeyConfigHelper$ShortcutFile",
                "com.limelight.profiles.ProfilesManager$ProfilesData",
                "com.limelight.binding.input.evdev.EvdevCaptureProvider",
                "com.limelight.binding.audio.usb.UsbAudioNative",
                "com.limelight.nvstream.jni.MoonBridge")));
        for (String name : found) {
            assertTrue("no keep rule for " + name, isKept(name));
        }
    }

    private static void assertAllKept(List<String> names) {
        List<String> missing = new ArrayList<>();
        for (String name : names) {
            try {
                Class.forName(name, false, ReleaseRulesTest.class.getClassLoader());
            } catch (ClassNotFoundException e) {
                throw new AssertionError(name + " no longer exists: update its rule and this list", e);
            }
            if (!isKept(name)) {
                missing.add(name);
            }
        }
        assertTrue("no keep rule for " + missing, missing.isEmpty());
    }

    private static boolean isKept(String name) {
        return keptWhole.stream().anyMatch(p -> p.matcher(name).matches());
    }

    /** Binary name of a class of this app as written in a source file, or null if it isn't one. */
    private static String ownClass(String written, String text, String self) {
        String nested = written.replace('.', '$');
        String outer = nested.contains("$") ? nested.substring(0, nested.indexOf('$')) : nested;
        List<String> candidates = new ArrayList<>();
        candidates.add(self + "$" + nested);
        candidates.add(self.substring(0, self.lastIndexOf('.') + 1) + nested);
        Matcher m = Pattern.compile("import (com\\.limelight\\.[\\w.]*\\.)" + outer + ";").matcher(text);
        if (m.find()) {
            candidates.add(m.group(1) + nested);
        }
        for (String name : candidates) {
            try {
                Class.forName(name, false, ReleaseRulesTest.class.getClassLoader());
                return name;
            } catch (ClassNotFoundException ignored) {
            }
        }
        return null;
    }

    /** In rules, * stops at a package separator and ** doesn't. */
    private static Pattern toRegex(String rule) {
        StringBuilder regex = new StringBuilder();
        for (String part : rule.split("(?<=\\*)(?!\\*)|(?<!\\*)(?=\\*)")) {
            regex.append(part.equals("**") ? ".*" : part.equals("*") ? "[^.]*" : Pattern.quote(part));
        }
        return Pattern.compile(regex.toString());
    }

    private static List<Path> sources() throws IOException {
        try (Stream<Path> files = Files.walk(SOURCES)) {
            return files.filter(f -> f.toString().endsWith(".java")).collect(Collectors.toList());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
