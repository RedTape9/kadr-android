package dev.kadr.iptv;

import java.util.*;
import java.util.regex.*;

/** Understands from which age something is suitable, in the ways guides write it. */
public final class AgeRating {
    private static final Pattern NUMBER = Pattern.compile("(?<!\\d)(\\d{1,2})(?!\\d)");
    private static final Map<String, Integer> NAMES = new HashMap<>();

    static {
        // The systems of the USA, where a letter stands for an age.
        NAMES.put("TV-Y", 0);
        NAMES.put("TV-G", 0);
        NAMES.put("G", 0);
        NAMES.put("U", 0);
        NAMES.put("PG", 8);
        NAMES.put("TV-PG", 8);
        NAMES.put("R", 17);
        NAMES.put("TV-MA", 17);
        NAMES.put("X", 18);
        NAMES.put("XXX", 18);
        NAMES.put("ADULT", 18);
        NAMES.put("ADULTS", 18);
    }

    private AgeRating() {}

    /** In years, or -1 if it does not tell. */
    public static int of(String rating) {
        String text = rating.trim().toUpperCase(Locale.ROOT);
        Integer known = NAMES.get(text);
        if (known != null) return known;
        Matcher number = NUMBER.matcher(text);
        // Shares such as 7/10 are opinions about the programme.
        if (text.contains("/") || !number.find()) return -1;
        int age = Integer.parseInt(number.group(1));
        return age <= 21 ? age : -1;
    }
}
