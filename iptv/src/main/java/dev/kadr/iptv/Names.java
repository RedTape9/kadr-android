package dev.kadr.iptv;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Different spellings of the same name become equal. */
public final class Names {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern QUALITY =
            Pattern.compile(
                    "(?<![\\p{L}\\p{N}])(8k|4k|uhd|fhd|full ?hd|hd\\+?|sd|hevc|h\\.?26[45]|x26[45]"
                            + "|2160[pi]|1080[pi]|720[pi]|576[pi]|raw|50 ?fps|60 ?fps)"
                            + "(?![\\p{L}\\p{N}])",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern BRACKETS = Pattern.compile("\\[[^\\]]*\\]|\\([^)]*\\)");
    private static final Pattern COUNTRY =
            Pattern.compile("^\\s*(?:\\|\\s*[a-z]{2,3}\\s*\\||[a-z]{2,3}\\s*[:|])\\s*(?=\\S)");
    private static final Pattern PUNCTUATION = Pattern.compile("[^\\p{L}\\p{N}+]+");

    private Names() {}

    /** For searching: lower case without accents and with single spaces. */
    public static String search(String name) {
        String result = name.toLowerCase(Locale.ROOT);
        if (!ascii(result)) {
            result = Normalizer.normalize(result, Normalizer.Form.NFKD);
            result = MARKS.matcher(result).replaceAll("").replace("ß", "ss");
        }
        return spaces(result);
    }

    /** For the programme guide: also without country, quality and punctuation. */
    public static String match(String name) {
        String result = search(name);
        String plain = COUNTRY.matcher(result).replaceFirst("");
        plain = BRACKETS.matcher(plain).replaceAll(" ");
        plain = withoutQuality(plain);
        plain = PUNCTUATION.matcher(plain).replaceAll("");
        return plain.isEmpty() ? PUNCTUATION.matcher(result).replaceAll("") : plain;
    }

    /** For recognizing a channel in another quality; country and additions still count. */
    public static String same(String name) {
        String result = search(name);
        String plain = PUNCTUATION.matcher(withoutQuality(result)).replaceAll("");
        return plain.isEmpty() ? PUNCTUATION.matcher(result).replaceAll("") : plain;
    }

    static String withoutQuality(String name) {
        return QUALITY.matcher(name).replaceAll(" ");
    }

    /** Identifiers in lists and guides often only differ in case. */
    public static String id(String id) {
        return id.trim().toLowerCase(Locale.ROOT);
    }

    /** The quality a name mentions, in upper case, or empty. */
    public static String quality(String name) {
        Matcher found = QUALITY.matcher(name);
        return found.find() ? found.group(1).toUpperCase(Locale.ROOT) : "";
    }

    /** Without line breaks and other control characters, which could smuggle in more headers. */
    static String line(String text) {
        for (int i = 0; i < text.length(); i++)
            if (Character.isISOControl(text.charAt(i)))
                return text.replaceAll("\\p{Cntrl}+", " ").trim();
        return text;
    }

    static String limit(String text, int length) {
        if (text.length() <= length) return text;
        return text.substring(0, Character.isHighSurrogate(text.charAt(length - 1)) ? length - 1 : length);
    }

    private static boolean ascii(String text) {
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) > 127) return false;
        return true;
    }

    private static String spaces(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean space = Character.isWhitespace(c) || Character.isSpaceChar(c);
            if (!space) result.append(c);
            else if (result.length() > 0 && result.charAt(result.length() - 1) != ' ')
                result.append(' ');
        }
        int end = result.length();
        return end > 0 && result.charAt(end - 1) == ' '
                ? result.substring(0, end - 1)
                : result.toString();
    }
}
