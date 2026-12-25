package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class MediaNameTest {
    /** One example per line: path | kind | title | year | season | episode | last | detail. */
    private static List<String[]> examples() throws IOException {
        List<String[]> result = new ArrayList<>();
        try (BufferedReader in =
                new BufferedReader(
                        new InputStreamReader(
                                MediaNameTest.class.getResourceAsStream("/names.txt"),
                                StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; )
                if (!line.isBlank() && !line.startsWith("#")) result.add(line.split("\\s*¦\\s*", -1));
        }
        return result;
    }

    @Test
    public void readsManyKindsOfNames() throws IOException {
        List<String> wrong = new ArrayList<>();
        List<String[]> examples = examples();
        for (String[] row : examples) {
            int slash = row[0].lastIndexOf('/');
            MediaName found =
                    MediaName.parse(
                            row[0].substring(slash + 1), slash < 0 ? "" : row[0].substring(0, slash));
            String expected = String.join(" ¦ ", Arrays.copyOfRange(row, 1, row.length)).trim();
            String actual = found.title() + (found.year() > 0 ? " (" + found.year() + ")" : "");
            if (found.kind() == MediaName.Kind.PRIVATE) actual = "-";
            if (found.kind() == MediaName.Kind.SERIES) {
                actual += " ¦ " + found.season() + "x" + found.episode();
                if (found.last() > found.episode()) actual += "-" + found.last();
                if (!found.detail().isEmpty()) actual += " ¦ " + found.detail();
            }
            if (!expected.equals(actual)) wrong.add(row[0] + "\n   -> " + actual + "\n   != " + expected);
        }
        assertEquals("", String.join("\n", wrong));
        assertTrue(examples.size() + " examples", examples.size() >= 150);
    }

    @Test
    public void longAndStrangeNamesAreHarmless() {
        for (String name : List.of("", ".", ".mkv", "[", "((((", "S01E01.mkv", " - ", "x".repeat(5000)))
            assertNotNull(MediaName.parse(name, "a//b/"));
        long start = System.nanoTime();
        MediaName.parse("a ".repeat(5000) + ".mkv");
        MediaName.parse("1-".repeat(5000) + "S01E01-E02-".repeat(100));
        assertTrue(System.nanoTime() - start < 2_000_000_000L);
    }

    @Test
    public void episodesOfOneSeriesShareTheirKey() {
        assertEquals(
                MediaName.parse("Dark.S01E01.mkv").key(), MediaName.parse("dark 2x03 Titel.mkv").key());
        assertNotEquals(MediaName.parse("Dark.mkv").key(), MediaName.parse("Dark.S01E01.mkv").key());
        assertEquals("", MediaName.parse("VID_20230401_101112.mp4").key());
    }
}
