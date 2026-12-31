package com.limelight.preferences;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

/** Every setting of 1.2.1 is still there once, and stores the same. The files of 1.2.1 are in the test resources. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {33})
public class SettingsGroupsTest {
    /** What decides about stored values, and about when a row can be used. */
    private static final String[] KEPT = {"android:defaultValue", "android:entries", "android:entryValues", "android:max",
            "android:dependency", "android:text", "seekbar:min", "seekbar:step", "seekbar:keyStep", "seekbar:divisor", "url",
            "android:title", "android:summary", "android:dialogTitle"};

    @BeforeClass
    public static void silenceLogs() {
        TestLogSuppressor.install();
    }

    private static Document parse(InputStream in) throws Exception {
        assertNotNull(in);
        try (InputStream stream = in) {
            return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(stream);
        }
    }

    private Document old(String file) throws Exception {
        return parse(getClass().getResourceAsStream("/settings-1.2.1/" + file));
    }

    /** The settings of a preferences.xml by key, in order. */
    private static Map<String, Element> settings(Document xml) {
        Map<String, Element> settings = new LinkedHashMap<>();
        NodeList all = xml.getElementsByTagName("*");
        for (int i = 0; i < all.getLength(); i++) {
            Element element = (Element) all.item(i);
            String key = element.getAttribute("android:key");
            if (!key.isEmpty() && !element.getTagName().equals("PreferenceCategory")) {
                assertFalse("Twice: " + key, settings.containsKey(key));
                settings.put(key, element);
            }
        }
        return settings;
    }

    private static Map<String, Element> now() throws Exception {
        return settings(parse(new FileInputStream(new File("src/main/res/xml/preferences.xml"))));
    }

    @Test
    public void groups_haveEverySettingOf121_once() throws Exception {
        List<String> grouped = new ArrayList<>();
        for (SettingsGroups group : SettingsGroups.values()) {
            grouped.addAll(group.keys);
        }
        assertEquals("A setting is in two groups", new HashSet<>(grouped).size(), grouped.size());
        assertEquals(settings(old("preferences.xml")).keySet(), new HashSet<>(grouped));
        assertEquals("The order on the screen", new ArrayList<>(now().keySet()), grouped);
    }

    @Test
    public void settings_storeWhatTheyStoredIn121() throws Exception {
        Map<String, Element> now = now();
        for (Map.Entry<String, Element> before : settings(old("preferences.xml")).entrySet()) {
            Element after = now.get(before.getKey());
            for (String attribute : KEPT) {
                if (before.getKey().equals("checkbox_vibrate_keyboard") && attribute.equals("android:title")) {
                    // It had the title of checkbox_vibrate_osc, in the same group: two rows with one name
                    assertEquals("@string/title_vibrate_keyboard", after.getAttribute(attribute));
                    continue;
                }
                if (before.getKey().equals("checkbox_remember_mouse_mode") && attribute.equals("android:dependency")) {
                    // It waited for "Mouse with controller", which it has nothing to do with
                    assertEquals("", after.getAttribute(attribute));
                    continue;
                }
                assertEquals(before.getKey() + " " + attribute, before.getValue().getAttribute(attribute), after.getAttribute(attribute));
            }
            String type = before.getValue().getTagName();
            if (!type.contains("ConfirmDelete")) {
                assertEquals(before.getKey(), type, after.getTagName());
            }
        }
    }

    @Test
    public void lists_offerTheValuesOf121() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        NodeList arrays = old("arrays.xml").getElementsByTagName("string-array");
        Map<String, List<String>> before = new LinkedHashMap<>();
        for (int i = 0; i < arrays.getLength(); i++) {
            List<String> values = new ArrayList<>();
            NodeList items = ((Element) arrays.item(i)).getElementsByTagName("item");
            for (int j = 0; j < items.getLength(); j++) {
                values.add(items.item(j).getTextContent());
            }
            before.put(((Element) arrays.item(i)).getAttribute("name"), values);
        }
        int checked = 0;
        for (Element setting : now().values()) {
            String values = setting.getAttribute("android:entryValues");
            if (!values.isEmpty()) {
                String name = values.substring("@array/".length());
                int id = context.getResources().getIdentifier(name, "array", context.getPackageName());
                assertArrayEquals(name, before.get(name).toArray(), context.getResources().getStringArray(id));
                checked++;
            }
        }
        assertTrue(checked > 10);
    }

    @Test
    public void groups_areInTheOrderOfTheDesign() {
        List<String> names = new ArrayList<>();
        Context context = ApplicationProvider.getApplicationContext();
        for (SettingsGroups group : SettingsGroups.values()) {
            names.add(context.getString(group.title));
        }
        assertEquals(Arrays.asList("Picture", "Sound and microphone", "Voice and phone", "Controller", "Mouse and keyboard",
                "On-screen controls", "Consoles and sharing", "App", "Advanced"), names);
    }
}
