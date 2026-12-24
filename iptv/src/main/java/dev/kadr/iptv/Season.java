package dev.kadr.iptv;

import java.util.*;

public record Season(int number, List<Episode> episodes) {
    /** Seasons and their episodes in ascending order. */
    public static List<Season> of(Collection<Episode> episodes) {
        Map<Integer, List<Episode>> seasons = new TreeMap<>();
        for (Episode episode : episodes)
            seasons.computeIfAbsent(episode.season(), unused -> new ArrayList<>()).add(episode);
        List<Season> result = new ArrayList<>();
        seasons.forEach(
                (number, entries) -> {
                    entries.sort(Comparator.comparingInt(Episode::number));
                    result.add(new Season(number, Collections.unmodifiableList(entries)));
                });
        return result;
    }
}
