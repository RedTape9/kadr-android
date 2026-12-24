package dev.kadr.iptv;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Removes what providers add to the names of channels. A rule that would leave nothing of a name
 * is not applied.
 *
 * @param prefix whether to remove a country in front, such as "DE |" or "UK:"
 * @param quality whether to remove words such as FHD or HEVC
 * @param brackets whether to remove everything in brackets
 * @param words further texts to remove, regardless of case
 */
public record NameRules(boolean prefix, boolean quality, boolean brackets, List<String> words) {
    public static final NameRules NONE = new NameRules(false, false, false, List.of());

    private static final Pattern PREFIX =
            Pattern.compile("^\\W{0,3}\\p{Lu}{2,3}\\s*[|:★•▎┃-]+\\s*(?=\\S)");
    private static final Pattern BRACKETS =
            Pattern.compile("\\s*(\\[[^\\]]*\\]|\\([^)]*\\)|\\{[^}]*\\})");

    public String apply(String name) {
        String result = name;
        if (prefix) result = keep(PREFIX.matcher(result).replaceFirst(""), result);
        if (brackets) result = keep(BRACKETS.matcher(result).replaceAll(" "), result);
        if (quality) result = keep(Names.withoutQuality(result), result);
        for (String word : words)
            if (!word.trim().isEmpty())
                result =
                        keep(
                                Pattern.compile(
                                                Pattern.quote(word.trim()),
                                                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                                        .matcher(result)
                                        .replaceAll(" "),
                                result);
        return result;
    }

    private static String keep(String shorter, String name) {
        String tidy = shorter.replaceAll("\\s+", " ").trim().replaceAll("(^[|:•-]+\\s*|\\s*[|:•-]+$)", "");
        return tidy.isEmpty() ? name : tidy;
    }
}
