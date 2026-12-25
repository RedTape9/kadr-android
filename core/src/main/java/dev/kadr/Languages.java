package dev.kadr;

import java.util.*;

/** Understands the languages media files give their tracks. */
public final class Languages {
    private static final Map<String, String> THREE_LETTERS = new HashMap<>();

    static {
        for (String language : Locale.getISOLanguages())
            try {
                THREE_LETTERS.put(new Locale(language).getISO3Language(), language);
            } catch (MissingResourceException unknown) {
                // Files cannot name it either.
            }
        // Matroska prefers the older, bibliographic codes.
        String[] older =
                ("alb sq arm hy baq eu bur my chi zh cze cs dut nl fre fr geo ka ger de gre el"
                                + " ice is mac mk mao mi may ms per fa rum ro slo sk tib bo wel cy")
                        .split(" ");
        for (int i = 0; i < older.length; i += 2) THREE_LETTERS.put(older[i], older[i + 1]);
    }

    private Languages() {}

    /** A language tag, or empty if the language is not known. */
    public static String tag(String code) {
        String lower = code.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty() || Arrays.asList("und", "mis", "mul", "zxx").contains(lower)) return "";
        if (lower.length() == 3) return THREE_LETTERS.getOrDefault(lower, lower);
        return lower.length() == 2 ? lower : code.trim();
    }

    /** The name someone gave a track, without what the engine adds. */
    public static String title(String name) {
        String title = name.replaceAll(" - \\[[^\\]]*\\]$", "").trim();
        return title.matches("\\p{L}+ \\d+") ? "" : title;
    }
}
