package dev.kadr.iptv;

import java.util.HashMap;
import java.util.Map;

/**
 * Keys for lists without own identifiers. They depend on what a channel is called, not on its
 * address, position or group, because providers change those with every update. Only hashes are
 * kept in memory.
 */
public final class StableKeys {
    private final Map<Long, Integer> counts = new HashMap<>();
    private final Map<Long, Integer> places = new HashMap<>();

    /**
     * The same channel listed twice in a group gets the same key: it is a further variant. In
     * another group it is an entry of its own.
     */
    public String channel(String guideId, String name, String group) {
        String base = base(guideId, name);
        long hash = hash(base);
        Integer number =
                places.computeIfAbsent(
                        hash(base + '\n' + group), unused -> counts.merge(hash, 1, Integer::sum));
        return numbered(base, number);
    }

    /** Every call returns another key. */
    public String unique(String guideId, String name) {
        String base = base(guideId, name);
        return numbered(base, counts.merge(hash(base), 1, Integer::sum));
    }

    private static String base(String guideId, String name) {
        return Names.id(guideId) + '|' + Names.search(name);
    }

    private static String numbered(String base, int number) {
        return number == 1 ? base : base + '#' + number;
    }

    private static long hash(String text) {
        long result = 0xcbf29ce484222325L;
        for (int i = 0; i < text.length(); i++) result = (result ^ text.charAt(i)) * 0x100000001b3L;
        return result;
    }
}
