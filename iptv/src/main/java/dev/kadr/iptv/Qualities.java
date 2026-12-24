package dev.kadr.iptv;

import java.util.*;
import java.util.function.Function;

/** Compares variants by the quality that their name promises. */
public final class Qualities {
    private Qualities() {}

    /** Lines of the picture, or 0 if the label does not tell. */
    public static int lines(String label) {
        String text = label.toUpperCase(Locale.ROOT).replace(" ", "");
        if (text.startsWith("8K")) return 4320;
        if (text.startsWith("4K") || text.startsWith("UHD") || text.startsWith("2160")) return 2160;
        if (text.startsWith("FHD") || text.startsWith("FULLHD") || text.startsWith("1080"))
            return 1080;
        if (text.startsWith("HD") || text.startsWith("720")) return 720;
        if (text.startsWith("SD") || text.startsWith("576")) return 576;
        return 0;
    }

    /**
     * Puts the best variant that is allowed first, followed by the others as alternatives. Those
     * above the limit come last, the smallest of them first. Equal ones keep their order.
     *
     * @param limit most lines of the picture, or 0
     */
    public static <T> List<T> order(List<T> variants, Function<T, String> label, int limit) {
        List<T> result = new ArrayList<>(variants);
        result.sort(Comparator.comparingInt(variant -> rank(lines(label.apply(variant)), limit)));
        return result;
    }

    private static int rank(int lines, int limit) {
        // A name without quality mostly means the standard one.
        int known = lines == 0 ? 600 : lines;
        return limit > 0 && known > Math.max(limit, 600) ? 10_000 + known : -known;
    }
}
