package dev.kadr.iptv;

import java.util.*;

public record Season(int number, List<Episode> episodes) {
    /**
     * The episode that follows, also in the next season; the previous one for -1.
     *
     * @return null at the end
     */
    public static Episode step(List<Season> seasons, String key, int direction) {
        List<Episode> all = new ArrayList<>();
        // Specials have the number 0 and are not part of the story.
        boolean special = false;
        for (Season season : seasons)
            for (Episode episode : season.episodes())
                if (episode.key().equals(key)) special = season.number() == 0;
        for (Season season : seasons)
            if (season.number() == 0 == special) all.addAll(season.episodes());
        for (int i = 0; i < all.size(); i++)
            if (all.get(i).key().equals(key)) {
                int next = i + direction;
                return next < 0 || next >= all.size() ? null : all.get(next);
            }
        return null;
    }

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
