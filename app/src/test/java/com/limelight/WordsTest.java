package com.limelight;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

/** Every word that a user reads: there in English and in Italian, with this app's name, and in the resources. */
public class WordsTest {
    private static final Path RES = Paths.get("src/main/res");
    private static final List<Path> JAVA = Arrays.asList(Paths.get("src/main/java"), Paths.get("src/root/java"));

    private static final Pattern PLACEHOLDER = Pattern.compile("%(?:\\d+\\$)?[-#+0,(]*\\d*(?:\\.\\d+)?[a-zA-Z%]");
    private static final Pattern OLD_NAME = Pattern.compile("pheme|artemis|moonlight", Pattern.CASE_INSENSITIVE);
    private static final Pattern ADDRESS = Pattern.compile("https?://\\S+|\\S+@\\S+");

    /** Texts that name Artemis on purpose: a credit, and data that belongs to its community. */
    private static final Set<String> CREDITS = new HashSet<>(Arrays.asList(
            "summary_software_update", "summary_performance_link", "email_prefix_message", "email_subject"));

    /** An address, a subject that its readers sort by, and the app's own name. */
    private static final Set<String> NOT_TRANSLATED = new HashSet<>(Arrays.asList("email_recipient", "email_subject", "home_name"));

    /** Words that Italian has too, names, and keys. A text of numbers and signs needs no entry. */
    private static final Set<String> SAME_IN_ITALIAN = new HashSet<>(Arrays.asList(
            "120 FPS", "30 FPS", "60 FPS", "90 FPS", "Alt + F4", "App", "Bitrate", "Controller",
            "Ctrl + Alt + Tab", "Ctrl + V", "Decoder:", "Esc", "FPS", "HDR", "HDR:", "ID:", "Mbps", "Menu",
            "Mouse", "Multi-touch", "No", "OK", "Off", "On", "Online", "PC", "Picture-in-picture", "Stereo", "TV",
            "Touch", "UUID:", "VID_PID:", "Win + D", "Win + G (Xbox Game Bar)", "Zoom", "ms", "no"));

    /** Names of locks, which only Android's bug reports show. */
    private static final Set<String> INTERNAL_NAMES = new HashSet<>(Arrays.asList(
            "Moonlight High Perf Lock", "Moonlight Low Latency Lock"));

    /** The caps of keys and buttons, and units: the same in every language. */
    private static final Pattern NOT_A_WORD = Pattern.compile("[^\\p{L}]*|%|ms|dp|tools:.*");
    private static final Set<String> KEY_CAPS_ONLY = Collections.singleton("layout_axixi_keyboard.xml");

    private static List<Path> files(Path root, String suffix) throws IOException {
        try (Stream<Path> all = Files.walk(root)) {
            return all.filter(p -> p.toString().endsWith(suffix)).sorted().collect(Collectors.toList());
        }
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    private static List<String> languages() throws IOException {
        try (Stream<Path> all = Files.list(RES)) {
            return all.map(p -> p.getFileName().toString()).filter(n -> n.startsWith("values"))
                    .filter(n -> Files.isRegularFile(RES.resolve(n).resolve("strings.xml")))
                    .sorted().collect(Collectors.toList());
        }
    }

    /** The strings of one language, without those that say they aren't to be translated if told so. */
    private static Map<String, String> strings(String folder, boolean translatableOnly) throws Exception {
        Map<String, String> found = new LinkedHashMap<>();
        for (Path file : files(RES.resolve(folder), ".xml")) {
            NodeList nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(file.toFile()).getElementsByTagName("string");
            for (int i = 0; i < nodes.getLength(); i++) {
                Element string = (Element) nodes.item(i);
                if (!translatableOnly || !"false".equals(string.getAttribute("translatable"))) {
                    assertFalse(string.getAttribute("name") + " is there twice in " + folder,
                            found.containsKey(string.getAttribute("name")));
                    found.put(string.getAttribute("name"), string.getTextContent());
                }
            }
        }
        return found;
    }

    private static List<String> placeholders(String text) {
        List<String> found = new ArrayList<>(), numbered = new ArrayList<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            // The ones without a number are filled in the order they are written
            (matcher.group().contains("$") ? numbered : found).add(matcher.group());
        }
        Collections.sort(numbered);
        found.addAll(numbered);
        return found;
    }

    private static void assertNone(String what, List<String> found) {
        assertTrue(what + " (" + found.size() + "):\n" + String.join("\n", found), found.isEmpty());
    }

    @Test
    public void italian_hasEveryText() throws Exception {
        Set<String> missing = new TreeSet<>(strings("values", true).keySet());
        missing.removeAll(strings("values-it", false).keySet());
        assertNone("Not in Italian", new ArrayList<>(missing));
    }

    @Test
    public void italian_isNotTheEnglishText() throws Exception {
        Map<String, String> italian = strings("values-it", false);
        List<String> same = new ArrayList<>();
        for (Map.Entry<String, String> text : strings("values", true).entrySet()) {
            String words = PLACEHOLDER.matcher(text.getValue()).replaceAll("").replace("\"", "").trim();
            if (text.getValue().equals(italian.get(text.getKey())) && Pattern.compile("\\p{L}{2}").matcher(words).find()
                    && !SAME_IN_ITALIAN.contains(words)) {
                same.add(text.getKey() + ": " + words);
            }
        }
        assertNone("Still in English", same);
    }

    @Test
    public void onlyNames_areLeftOutOfTranslation() throws Exception {
        Set<String> leftOut = new HashSet<>(strings("values", false).keySet());
        leftOut.removeAll(strings("values", true).keySet());
        assertEquals(NOT_TRANSLATED, leftOut);
    }

    @Test
    public void apostrophes_areCurly() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String language : languages()) {
            boolean ours = language.equals("values") || language.equals("values-it");
            Pattern straight = Pattern.compile(ours ? "'" : "\\p{L}\\\\?'\\p{L}");
            for (Map.Entry<String, String> text : strings(language, false).entrySet()) {
                if (straight.matcher(text.getValue()).find()) {
                    wrong.add(language + " " + text.getKey());
                }
            }
        }
        if (Pattern.compile("\\p{L}'\\p{L}").matcher(read(Paths.get("src/main/assets/phone_keyboard/index.html"))).find()) {
            wrong.add("the phone's page");
        }
        assertNone("A straight apostrophe", wrong);
    }

    /** Opossum Play runs on phones and tablets too. */
    @Test
    public void phoneKeyboard_doesNotTakeTheDeviceForATv() throws Exception {
        for (String language : Arrays.asList("values", "values-it")) {
            for (Map.Entry<String, String> text : strings(language, false).entrySet()) {
                if (text.getKey().startsWith("phone_")) {
                    assertFalse(text.getKey(), text.getValue().contains("TV"));
                }
            }
        }
        assertFalse(read(Paths.get("src/main/assets/phone_keyboard/index.html")).contains("TV"));
    }

    @Test
    public void everyLanguage_hasOnlyTextsThatEnglishHas_withTheSamePlaceholders() throws Exception {
        Map<String, String> english = strings("values", false);
        List<String> wrong = new ArrayList<>();
        for (String language : languages()) {
            for (Map.Entry<String, String> text : strings(language, false).entrySet()) {
                String original = english.get(text.getKey());
                if (original == null) {
                    wrong.add(language + " " + text.getKey() + ": not in English");
                } else if (!placeholders(original).equals(placeholders(text.getValue()))) {
                    wrong.add(language + " " + text.getKey() + ": " + placeholders(original) + " / " + placeholders(text.getValue()));
                }
            }
        }
        assertNone("Wrong", wrong);
    }

    @Test
    public void noText_hasAnOldName() throws Exception {
        List<String> wrong = new ArrayList<>();
        for (String language : languages()) {
            for (Map.Entry<String, String> text : strings(language, false).entrySet()) {
                if (!CREDITS.contains(text.getKey()) && OLD_NAME.matcher(ADDRESS.matcher(text.getValue()).replaceAll("")).find()) {
                    wrong.add(language + " " + text.getKey() + ": " + text.getValue());
                }
            }
        }
        assertNone("An old name", wrong);
    }

    @Test
    public void everyText_isUsed() throws Exception {
        StringBuilder code = new StringBuilder();
        for (Path root : Arrays.asList(Paths.get("src/main"), Paths.get("src/root"))) {
            for (String suffix : Arrays.asList(".java", ".xml")) {
                for (Path file : files(root, suffix)) {
                    code.append(read(file)).append('\n');
                }
            }
        }
        Set<String> used = new HashSet<>();
        Matcher matcher = Pattern.compile("(?:R\\.string\\.|@string/)(\\w+)").matcher(code);
        while (matcher.find()) {
            used.add(matcher.group(1));
        }
        Set<String> unused = new TreeSet<>(strings("values", false).keySet());
        unused.removeAll(used);
        assertNone("Not used", new ArrayList<>(unused));
    }

    @Test
    public void choicesOfOneSetting_haveDifferentNames() throws Exception {
        NodeList arrays = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(RES.resolve("values/arrays.xml").toFile()).getElementsByTagName("string-array");
        for (int i = 0; i < arrays.getLength(); i++) {
            NodeList items = ((Element) arrays.item(i)).getElementsByTagName("item");
            Set<String> texts = new HashSet<>();
            for (int j = 0; j < items.getLength(); j++) {
                texts.add(items.item(j).getTextContent());
            }
            assertEquals(((Element) arrays.item(i)).getAttribute("name"), items.getLength(), texts.size());
        }
    }

    @Test
    public void screensAndSettings_takeTheirWordsFromTheResources() throws Exception {
        Set<String> readable = new HashSet<>(Arrays.asList("android:text", "android:hint", "android:title", "android:summary",
                "android:contentDescription", "android:label", "android:dialogTitle", "android:dialogMessage",
                "android:description", "android:tooltipText"));
        List<Path> screens = new ArrayList<>(files(RES, ".xml"));
        screens.removeIf(p -> p.getParent().getFileName().toString().startsWith("values"));
        screens.add(Paths.get("src/main/AndroidManifest.xml"));
        List<String> wrong = new ArrayList<>();
        for (Path file : screens) {
            if (KEY_CAPS_ONLY.contains(file.getFileName().toString())) {
                continue;
            }
            NodeList nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file.toFile()).getElementsByTagName("*");
            for (int i = 0; i < nodes.getLength(); i++) {
                for (int j = 0; j < nodes.item(i).getAttributes().getLength(); j++) {
                    Node attribute = nodes.item(i).getAttributes().item(j);
                    String value = attribute.getNodeValue();
                    if (readable.contains(attribute.getNodeName()) && !value.startsWith("@") && !value.startsWith("?")
                            && !NOT_A_WORD.matcher(value).matches()) {
                        wrong.add(file.getFileName() + ": " + attribute);
                    }
                }
            }
        }
        // The full keyboard has key caps, and one word
        for (String word : Arrays.asList("Hide", "KBD")) {
            assertFalse(read(RES.resolve("layout/layout_axixi_keyboard.xml")).contains("android:text=\"" + word));
        }
        assertNone("Written in the layout", wrong);
    }

    @Test
    public void code_takesItsWordsFromTheResources() throws Exception {
        Pattern shown = Pattern.compile("(?:setText|setTitle|setMessage|makeText|ShortMessage\\.show|setContentDescription|setHint"
                + "|setSummary|setDialogTitle|setContentTitle|setContentText|displayDialog|Question\\.show"
                + "|displayTransientMessage|set(?:Positive|Negative|Neutral)Button|ActionItem|html)\\s*\\([^;]*;");
        Pattern string = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");
        Pattern word = Pattern.compile("\\p{L}{3}");
        Set<String> notShown = new HashSet<>(Arrays.asList("os.version", "LastNotifiedCrashCount"));
        // Not read by a user: what the log calls the action that failed
        Pattern forTheLog = Pattern.compile("NetworkErrors\\.explain\\([^\"]*\"[^\"]*\"");
        List<String> wrong = new ArrayList<>();
        for (Path root : JAVA) {
            for (Path file : files(root, ".java")) {
                String code = read(file).replaceAll("(?m)^\\s*//.*$", "");
                Matcher call = shown.matcher(code);
                while (call.find()) {
                    // A text can come by way of a variable
                    StringBuilder shownHere = new StringBuilder(call.group());
                    Matcher name = Pattern.compile("(?<![\\w.\"])[a-z]\\w*(?!\\w|\\s*[(.])").matcher(string.matcher(call.group()).replaceAll("\"\""));
                    while (name.find()) {
                        Matcher value = Pattern.compile("(?:String|CharSequence)\\s+" + name.group() + "\\s*=([^;]*);").matcher(code);
                        while (value.find()) {
                            // A parameter's name isn't a text
                            shownHere.append(' ').append(value.group(1).replaceAll("\\.get\\w*\\(\\s*\"[^\"]*\"", ""));
                        }
                    }
                    Matcher text = string.matcher(forTheLog.matcher(shownHere).replaceAll(""));
                    while (text.find()) {
                        if (word.matcher(text.group(1).replaceAll("\\\\u\\w{4}", "")).find() && !notShown.contains(text.group(1))) {
                            wrong.add(file.getFileName() + ": " + text.group());
                        }
                    }
                }
            }
        }
        assertNone("Written in the code", wrong);
    }

    /** Texts that reach the screen another way: device names, details windows and what a phone's browser shows. */
    @Test
    public void code_hasNoneOfTheTextsThatWereWrittenThere() throws Exception {
        Map<String, List<String>> old = new HashMap<>();
        old.put("phonekeyboard/PhoneKeyboardApi.java", Arrays.asList("Pheme on the TV", "pairing link has expired", "Android phone"));
        old.put("phonekeyboard/PhoneKeyboardService.java", Arrays.asList("<title>Pheme", "page missing"));
        old.put("binding/audio/MicrophoneCaptureManager.java", Arrays.asList("headset microphone\"", "\"Built-in microphone", "\"Input device"));
        old.put("binding/audio/usb/UsbAudioManager.java", Collections.singletonList("\"USB headset\""));
        old.put("preferences/SettingsFragment.java", Collections.singletonList("\"USB headset\""));
        old.put("Game.java", Arrays.asList("\"no permission\"", "\"headset mic off", "\"capture failed"));
        old.put("voicetyping/DiscoveringTranscriber.java", Collections.singletonList("\"Searching for"));
        old.put("home/ConsoleMenu.java", Collections.singletonList("computer.toString()"));
        old.put("home/HomeGames.java", Collections.singletonList("app.toString()"));
        List<String> wrong = new ArrayList<>();
        for (Map.Entry<String, List<String>> file : old.entrySet()) {
            String code = read(Paths.get("src/main/java/com/limelight", file.getKey()));
            for (String text : file.getValue()) {
                if (code.contains(text)) {
                    wrong.add(file.getKey() + ": " + text);
                }
            }
        }
        assertNone("Written in the code", wrong);
    }

    @Test
    public void code_hasNoOldNameInAText() throws Exception {
        // A text has words around the name; a file name, a setting or an id has none
        Pattern text = Pattern.compile("\"((?:[^\"\\\\\\n]|\\\\.)*)\"");
        List<String> wrong = new ArrayList<>();
        for (Path root : JAVA) {
            for (Path file : files(root, ".java")) {
                for (String line : read(file).split("\n")) {
                    if (line.trim().startsWith("//") || line.trim().startsWith("*") || line.contains("LimeLog.")) {
                        continue;
                    }
                    Matcher matcher = text.matcher(line);
                    while (matcher.find()) {
                        String found = ADDRESS.matcher(matcher.group(1)).replaceAll("");
                        if (OLD_NAME.matcher(found).find() && !INTERNAL_NAMES.contains(found) && found.matches(".*[ <>].*")) {
                            wrong.add(file.getFileName() + ": " + matcher.group());
                        }
                    }
                }
            }
        }
        assertNone("An old name", wrong);
    }

    @Test
    public void shortcut_doesNotPromiseAQuestion() throws Exception {
        assertFalse(strings("values", false).get("screens_start_another_game").contains("asked"));
        assertFalse(strings("values-it", false).get("screens_start_another_game").contains("chiesto"));
    }

    @Test
    public void build_hasNoTextThatNothingUses() throws Exception {
        assertFalse(read(Paths.get("build.gradle")).contains("obtainium"));
    }
}
