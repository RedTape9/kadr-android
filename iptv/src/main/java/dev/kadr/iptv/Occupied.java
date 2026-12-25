package dev.kadr.iptv;

import java.util.*;

/** Counts how many connections a source needs at once. */
public final class Occupied {
    /** Something that needs one connection for a while. */
    public record Period(String name, long start, long stop) {
        boolean covers(long time) {
            return start <= time && time < stop;
        }
    }

    private Occupied() {}

    /**
     * What is in the way of another connection.
     *
     * @param limit connections allowed at the same time, or 0 if unknown
     * @return names of what overlaps at the worst moment; empty if there is room for it
     */
    public static List<String> conflicts(List<Period> known, Period wanted, int limit) {
        if (limit <= 0) return List.of();
        List<Long> moments = new ArrayList<>(List.of(wanted.start()));
        // The number only grows where something starts.
        for (Period each : known) if (wanted.covers(each.start())) moments.add(each.start());
        Collections.sort(moments);
        List<String> worst = List.of();
        for (long moment : moments) {
            List<String> names = new ArrayList<>();
            for (Period each : known) if (each.covers(moment)) names.add(each.name());
            if (names.size() > worst.size()) worst = names;
        }
        return worst.size() >= limit ? worst : List.of();
    }
}
