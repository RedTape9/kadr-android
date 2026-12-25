package dev.kadr;

import dev.kadr.iptv.*;

import java.util.*;

/**
 * A film or series with everything known about it.
 *
 * @param details loaded for it, completed by what the catalog says
 * @param failure why the provider could not be asked for more, or null
 */
record Title(IptvEntry entry, Details details, List<Season> seasons, IptvException failure) {
    static Title of(
            IptvEntry entry,
            IptvDetails basics,
            Details loaded,
            List<Season> seasons,
            IptvException failure) {
        Details more =
                loaded != null
                        ? loaded
                        : new Details("", "", "", "", "", "", 0, 0, "", "", "");
        Details complete =
                new Details(
                        first(more.plot(), basics.plot()),
                        more.cast(),
                        more.director(),
                        more.genre(),
                        more.country(),
                        first(more.rating(), basics.rating()),
                        more.year() > 0 ? more.year() : basics.year(),
                        more.duration() > 0 ? more.duration() : basics.duration(),
                        more.trailer(),
                        first(more.poster(), entry.logo()),
                        more.backdrop());
        return new Title(entry, complete, seasons, failure);
    }

    private static String first(String preferred, String other) {
        return preferred.isEmpty() ? other : preferred;
    }

    /** The episode to watch now: the last one if it was not finished, or the one after it. */
    Episode next(Map<String, IptvProgress.State> progress) {
        IptvProgress.State last = null;
        for (IptvProgress.State each : progress.values())
            if (last == null || each.updated() > last.updated()) last = each;
        Episode first = null, found = null;
        for (Season season : seasons)
            for (Episode episode : season.episodes()) {
                if (first == null && season.number() > 0) first = episode;
                if (last != null && episode.key().equals(last.part())) found = episode;
            }
        if (first == null && !seasons.isEmpty()) first = seasons.get(0).episodes().get(0);
        if (found == null) return first;
        if (last.position() > 0 || !last.finished()) return found;
        Episode after = Season.step(seasons, found.key(), 1);
        return after == null ? found : after;
    }
}
