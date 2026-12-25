package dev.kadr;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** What of the library belongs to the films and series. */
public final class TitleShelves {
    private final List<Titles.Title> titles;

    public TitleShelves(List<Titles.Title> titles) {
        this.titles = titles.stream().filter(TitleShelves::known).collect(Collectors.toList());
    }

    /** A film needs a year or an entry in a catalogue, or every clip would be one. */
    private static boolean known(Titles.Title title) {
        return title.series() || title.work() != null || title.year() > 0;
    }

    public List<Titles.Title> films() {
        return some(title -> !title.series());
    }

    public List<Titles.Title> series() {
        return some(Titles.Title::series);
    }

    /** Started but not finished; what was seen last comes first. */
    public List<Titles.Title> started() {
        List<Titles.Title> result = some(title -> latest(title).position() > 0);
        result.sort(Comparator.comparingLong(title -> -latest(title).seen()));
        return result;
    }

    public List<Titles.Title> find(String query) {
        return some(title -> SearchText.matches(query, title.name()));
    }

    /** The started video that was seen last, or simply the first one. */
    public static Video latest(Titles.Title title) {
        return title.parts().stream()
                .map(Titles.Part::video)
                .filter(video -> video.position() > 0)
                .max(Comparator.comparingLong(Video::seen))
                .orElse(title.parts().get(0).video());
    }

    private List<Titles.Title> some(Predicate<Titles.Title> wanted) {
        return titles.stream().filter(wanted).collect(Collectors.toList());
    }
}
