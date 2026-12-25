package dev.kadr;

import java.util.*;

/** Compares what was watched here with what a service knows, and says what either side lacks. */
public final class Reconciliation {
    /**
     * @param watched when it was finished, or 0 if it was not
     * @param position in percent
     * @param time when it was last played here, or 0 if unknown
     */
    public record Local(String uri, Trakt.Item item, long watched, double position, long time) {}

    /**
     * @param upload finished here only
     * @param finished addresses of videos that were finished elsewhere
     * @param positions in percent by address, where the other side is newer
     */
    public record Changes(
            List<Trakt.Watched> upload, Set<String> finished, Map<String, Double> positions) {}

    private Reconciliation() {}

    public static Changes compare(
            List<Local> here, List<Trakt.Watched> watched, List<Trakt.Paused> paused) {
        Map<String, Trakt.Watched> known = new HashMap<>();
        for (Trakt.Watched each : watched)
            for (String name : each.item().names()) known.putIfAbsent(name, each);
        Map<String, Trakt.Paused> started = new HashMap<>();
        for (Trakt.Paused each : paused)
            for (String name : each.item().names()) started.putIfAbsent(name, each);
        List<Trakt.Watched> upload = new ArrayList<>();
        Set<String> finished = new HashSet<>(), sent = new HashSet<>();
        Map<String, Double> positions = new HashMap<>();
        for (Local local : here) {
            Trakt.Watched there = find(known, local.item());
            if (there != null && local.watched() == 0) finished.add(local.uri());
            // Several files can hold the same film.
            if (there == null && local.watched() > 0 && !local.item().names().isEmpty() && sent.add(local.item().names().get(0)))
                upload.add(new Trakt.Watched(local.item(), local.watched()));
            Trakt.Paused position = find(started, local.item());
            boolean newer = position != null && position.time() > local.time();
            if (newer && position.percent() > 0 && position.percent() < 98)
                positions.put(local.uri(), position.percent());
        }
        return new Changes(upload, finished, positions);
    }

    private static <T> T find(Map<String, T> known, Trakt.Item item) {
        for (String name : item.names()) if (known.containsKey(name)) return known.get(name);
        return null;
    }
}
