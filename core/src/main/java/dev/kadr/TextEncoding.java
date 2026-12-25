package dev.kadr;

import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;

/** Finds out how a subtitle file is encoded. Old files do not say it, so it takes a guess. */
public final class TextEncoding {
    /** Empty means to find out. */
    public static final List<String> NAMES =
            Arrays.asList(
                    "",
                    "UTF-8",
                    "windows-1252",
                    "windows-1250",
                    "windows-1251",
                    "KOI8-R",
                    "KOI8-U",
                    "IBM866",
                    "windows-1253",
                    "windows-1254",
                    "windows-1255",
                    "windows-1256",
                    "windows-1257",
                    "GB18030",
                    "Big5",
                    "Shift_JIS",
                    "EUC-KR");

    private TextEncoding() {}

    /**
     * @param name one of {@link #NAMES}
     * @param language of the file or, if unknown, of the user; empty if neither is known
     */
    public static String decode(byte[] data, String name, String language) {
        Charset charset = known(name);
        if (charset == null) charset = detect(data, language);
        String text = new String(data, charset);
        return text.startsWith("\ufeff") ? text.substring(1) : text;
    }

    private static Charset known(String name) {
        try {
            return name.isEmpty() ? null : Charset.forName(name);
        } catch (IllegalArgumentException missing) {
            return null;
        }
    }

    static Charset detect(byte[] data, String language) {
        if (starts(data, 0xef, 0xbb, 0xbf)) return StandardCharsets.UTF_8;
        if (starts(data, 0xff, 0xfe)) return StandardCharsets.UTF_16LE;
        if (starts(data, 0xfe, 0xff)) return StandardCharsets.UTF_16BE;
        Charset wide = wide(data);
        if (wide != null) return wide;
        if (valid(data, StandardCharsets.UTF_8)) return StandardCharsets.UTF_8;
        Charset best = null;
        double most = Double.NEGATIVE_INFINITY;
        List<String> usual = usual(language);
        for (String name : candidates(usual)) {
            Charset charset = known(name);
            if (charset == null) continue;
            double score = score(new String(data, 0, Math.min(data.length, 1 << 16), charset));
            if (usual.contains(name)) score += .15;
            if (score > most) {
                most = score;
                best = charset;
            }
        }
        return best == null ? StandardCharsets.ISO_8859_1 : best;
    }

    private static boolean starts(byte[] data, int... mark) {
        if (data.length < mark.length) return false;
        for (int i = 0; i < mark.length; i++) if ((data[i] & 0xff) != mark[i]) return false;
        return true;
    }

    /** Two bytes per character without a mark: every digit then has a zero byte. */
    private static Charset wide(byte[] data) {
        int even = 0, odd = 0, length = Math.min(data.length, 2000);
        for (int i = 0; i < length; i++)
            if (data[i] == 0) {
                if (i % 2 == 0) even++;
                else odd++;
            }
        if (odd > length / 5) return StandardCharsets.UTF_16LE;
        return even > length / 5 ? StandardCharsets.UTF_16BE : null;
    }

    private static boolean valid(byte[] data, Charset charset) {
        try {
            charset.newDecoder().decode(ByteBuffer.wrap(data));
            return true;
        } catch (CharacterCodingException other) {
            return false;
        }
    }

    private static List<String> usual(String language) {
        return switch (language.split("-")[0]) {
            case "ru", "bg", "sr", "mk", "be" ->
                    Arrays.asList("windows-1251", "KOI8-R", "IBM866");
            case "uk" -> Arrays.asList("windows-1251", "KOI8-U");
            case "pl", "cs", "sk", "hu", "sl", "hr", "ro", "bs", "sq" -> List.of("windows-1250");
            case "tr", "az" -> List.of("windows-1254");
            case "el" -> List.of("windows-1253");
            case "ar", "fa", "ur" -> List.of("windows-1256");
            case "he", "iw" -> List.of("windows-1255");
            case "lt", "lv", "et" -> List.of("windows-1257");
            case "zh" -> Arrays.asList("GB18030", "Big5");
            case "ja" -> List.of("Shift_JIS");
            case "ko" -> List.of("EUC-KR");
            default -> List.of("windows-1252");
        };
    }

    /** Scripts that look alike in several encodings only take part if the language suggests it. */
    private static List<String> candidates(List<String> usual) {
        List<String> result = new ArrayList<>(usual);
        for (String name : Arrays.asList("windows-1252", "windows-1251", "KOI8-R", "IBM866"))
            if (!result.contains(name)) result.add(name);
        return result;
    }

    /** Rewards words of one script in lower case, as text of films mostly is. */
    private static double score(String text) {
        double points = 0;
        int foreign = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 128) continue;
            foreign++;
            char before = i > 0 ? text.charAt(i - 1) : ' ';
            char after = i + 1 < text.length() ? text.charAt(i + 1) : ' ';
            if (c == '\ufffd' || c < 160) points -= 3;
            else if (!Character.isLetter(c)) points += "«»„“”’–—…¿¡♪\u00a0".indexOf(c) >= 0 ? 0 : -1;
            else {
                boolean latin = Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN;
                points += Character.isUpperCase(c) && Character.isLowerCase(before) ? -1 : .5;
                if (Character.isLetter(before)) points += same(before, c) ? .25 : -1;
                // Accented letters rarely stand next to each other.
                if (latin && Character.isLetter(after) && after >= 128) points -= 1;
                // The rarer letters of Cyrillic are common in the wrong encoding.
                if (!latin && "\u043e\u0435\u0430\u0438\u043d\u0442\u0441\u0440\u0432\u043b".indexOf(c) >= 0) points += .5;
            }
        }
        return foreign == 0 ? 0 : points / foreign;
    }

    private static boolean same(char a, char b) {
        return Character.UnicodeScript.of(a) == Character.UnicodeScript.of(b);
    }
}
