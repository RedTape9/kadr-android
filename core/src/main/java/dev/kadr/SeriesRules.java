package dev.kadr;

import java.math.BigInteger;
import java.net.URLDecoder;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Collectors;

/** Finds out which videos belong together and in which order. */
public final class SeriesRules {
    private static final Pattern PARTS = Pattern.compile("\\d+|\\D+");
    private static final Pattern EPISODE =
            Pattern.compile("(?i)^(.*?)[\\W_]*(?:s\\d{1,2}[\\W_]*e\\d{1,3}|\\d{1,2}x\\d{2,3})(?!\\d)");

    private SeriesRules() {}

    /** 2 comes before 10; upper and lower case are the same. */
    public static final Comparator<String> NATURAL =
            (a, b) -> {
                Matcher one = PARTS.matcher(a.toLowerCase(Locale.ROOT));
                Matcher two = PARTS.matcher(b.toLowerCase(Locale.ROOT));
                while (true) {
                    boolean more = one.find();
                    if (!two.find()) return more ? 1 : 0;
                    if (!more) return -1;
                    int order = compare(one.group(), two.group());
                    if (order != 0) return order;
                }
            };

    private static int compare(String a, String b) {
        boolean numbers = Character.isDigit(a.charAt(0)) && Character.isDigit(b.charAt(0));
        return numbers ? new BigInteger(a).compareTo(new BigInteger(b)) : a.compareTo(b);
    }

    /** Empty if the address of a file does not tell. Streams have no folder. */
    static String folder(String uri) {
        if (!uri.startsWith("content://")) return "";
        int document = uri.lastIndexOf('/');
        try {
            String path = URLDecoder.decode(uri.substring(document + 1).replace("+", "%2B"), "UTF-8");
            int name = path.lastIndexOf('/');
            return name < 0 ? "" : uri.substring(0, document + 1) + path.substring(0, name);
        } catch (IllegalArgumentException | java.io.UnsupportedEncodingException damaged) {
            return "";
        }
    }

    /**
     * All videos in the folder of the chosen one, or the given queue if there are no others.
     *
     * @param library titles by address
     */
    public static List<String> queue(List<String> given, String uri, Map<String, String> library) {
        String folder = folder(uri);
        if (folder.isEmpty()) return given;
        List<String> episodes =
                library.keySet().stream()
                        .filter(other -> folder(other).equals(folder))
                        .sorted(Comparator.comparing(library::get, NATURAL))
                        .collect(Collectors.toList());
        return episodes.size() > 1 && episodes.contains(uri) ? episodes : given;
    }

    /** The same for all episodes, as far as folder and title tell. */
    public static String key(String uri, String title) {
        String folder = folder(uri);
        Matcher episode = EPISODE.matcher(title);
        String show =
                episode.find()
                        ? episode.group(1).replaceAll("[\\W_&&[^\\p{L}]]+", " ").trim()
                                .toLowerCase(Locale.ROOT)
                        : "";
        return folder.isEmpty() && show.isEmpty() ? uri : folder + "\n" + show;
    }
}
