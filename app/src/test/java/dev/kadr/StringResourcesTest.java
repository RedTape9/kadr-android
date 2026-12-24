package dev.kadr;

import static org.junit.Assert.*;

import android.icu.text.PluralRules;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.w3c.dom.*;

import java.io.File;
import java.util.*;
import java.util.regex.*;

import javax.xml.parsers.DocumentBuilderFactory;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StringResourcesTest {
    private static final File RES = new File("src/main/res");
    private static final Pattern PLACEHOLDER = Pattern.compile("%(?!%)(\\d+\\$)?[^a-zA-Z]*[a-zA-Z]");
    private final Map<String, Map<String, Element>> languages = new TreeMap<>();

    @Before
    public void read() throws Exception {
        File[] folders = RES.listFiles((dir, name) -> name.matches("values(-[a-z]{2})?"));
        assertNotNull(folders);
        for (File folder : folders) {
            File[] files = folder.listFiles((dir, name) -> name.matches("strings.*\\.xml"));
            if (files == null || files.length == 0) continue;
            Map<String, Element> entries = new TreeMap<>();
            for (File file : files)
                entries(file)
                        .forEach((key, entry) -> assertNull(key, entries.put(key, entry)));
            String name = folder.getName();
            languages.put(name.equals("values") ? "en" : name.substring(7), entries);
        }
    }

    private Map<String, Element> entries(File file) throws Exception {
        Map<String, Element> result = new TreeMap<>();
        NodeList nodes =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(file)
                        .getDocumentElement()
                        .getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element entry)) continue;
            if ("false".equals(entry.getAttribute("translatable"))) continue;
            assertNull("Duplicate in " + file, result.put(entry.getAttribute("name"), entry));
        }
        return result;
    }

    private Map<String, String> texts(Element entry) {
        Map<String, String> result = new TreeMap<>();
        NodeList items = entry.getElementsByTagName("item");
        for (int i = 0; i < items.getLength(); i++) {
            Element item = (Element) items.item(i);
            result.put(item.getAttribute("quantity"), item.getTextContent());
        }
        if (items.getLength() == 0) result.put("", entry.getTextContent());
        return result;
    }

    private Set<String> placeholders(String text) {
        Set<String> result = new TreeSet<>();
        Matcher found = PLACEHOLDER.matcher(text);
        while (found.find()) {
            assertNotNull("Placeholder without position: " + text, found.group(1));
            result.add(found.group());
        }
        return result;
    }

    @Test
    public void shipsEveryLanguageThatCanBeChosen() throws Exception {
        List<String> options = new ArrayList<>(Preferences.LANGUAGE.options());
        assertTrue(options.remove(""));
        assertEquals(languages.keySet(), new TreeSet<>(options));
        NodeList offered =
                DocumentBuilderFactory.newInstance()
                        .newDocumentBuilder()
                        .parse(new File(RES, "xml/locales_config.xml"))
                        .getElementsByTagName("locale");
        List<String> system = new ArrayList<>();
        for (int i = 0; i < offered.getLength(); i++)
            system.add(((Element) offered.item(i)).getAttribute("android:name"));
        assertEquals(options, system);
    }

    /** Lists every gap at once, with the English text, so that it can be handed to translators. */
    @Test
    public void nothingIsLeftToTranslate() {
        StringBuilder missing = new StringBuilder();
        languages.forEach(
                (language, entries) ->
                        languages
                                .get("en")
                                .forEach(
                                        (name, entry) -> {
                                            if (!entries.containsKey(name))
                                                missing.append("\nvalues-")
                                                        .append(language)
                                                        .append(" ")
                                                        .append(name)
                                                        .append(" = ")
                                                        .append(texts(entry));
                                        }));
        assertEquals("Missing translations:" + missing, 0, missing.length());
    }

    @Test
    public void everyLanguageHasTheSameEntries() {
        languages.forEach(
                (language, entries) -> {
                    assertEquals(language, languages.get("en").keySet(), entries.keySet());
                    entries.forEach(
                            (name, entry) ->
                                    assertEquals(
                                            language + " " + name,
                                            languages.get("en").get(name).getTagName(),
                                            entry.getTagName()));
                });
    }

    @Test
    public void everyTranslationIsFilledAndKeepsItsPlaceholders() {
        languages.forEach(
                (language, entries) ->
                        entries.forEach(
                                (name, entry) -> {
                                    var original = texts(languages.get("en").get(name)).values();
                                    var expected = placeholders(original.iterator().next());
                                    texts(entry)
                                            .forEach(
                                                    (quantity, text) -> {
                                                        String label =
                                                                language + " " + name + quantity;
                                                        assertFalse(label, text.isBlank());
                                                        assertEquals(
                                                                label,
                                                                expected,
                                                                placeholders(text));
                                                    });
                                }));
    }

    @Test
    public void pluralsCoverEveryQuantityOfTheirLanguage() {
        languages.forEach(
                (language, entries) -> {
                    Set<String> needed =
                            PluralRules.forLocale(Locale.forLanguageTag(language)).getKeywords();
                    long plurals =
                            entries.entrySet().stream()
                                    .filter(e -> e.getValue().getTagName().equals("plurals"))
                                    .peek(
                                            e ->
                                                    assertEquals(
                                                            language + " " + e.getKey(),
                                                            new TreeSet<>(needed),
                                                            texts(e.getValue()).keySet()))
                                    .count();
                    assertTrue(language, plurals > 0);
                });
    }
}
