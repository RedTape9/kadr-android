package dev.kadr;

import java.text.Normalizer;
import java.util.Locale;

public final class SearchText {
    private SearchText() {}

    /** Whether every word of the query occurs in one of the texts, ignoring case and accents. */
    public static boolean matches(String query, String... texts) {
        String all = simplify(String.join("\n", texts));
        for (String word : simplify(query).trim().split("\\s+"))
            if (!all.contains(word)) return false;
        return true;
    }

    /** Letters and digits only, so that different spellings of a title become equal. */
    public static String key(String text) {
        return simplify(text)
                .replace("ß", "ss")
                .replace("&", " and ")
                .replaceAll("['’`´]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
    }

    private static String simplify(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('ı', 'i');
    }
}
