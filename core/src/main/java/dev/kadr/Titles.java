package dev.kadr;

import java.util.*;
import java.util.function.Function;

/** Turns single videos into films and series with seasons. */
public final class Titles {
    /**
     * @param episode null for a film
     */
    public record Part(Video video, MediaName name, MediaWork.Episode episode) {
        public int season() {
            return episode != null ? episode.season() : name.season();
        }

        public int number() {
            return episode != null ? episode.number() : name.episode();
        }
    }

    /**
     * @param key stays the same as long as the same thing is meant
     * @param work null if only the names of the files are known
     * @param parts one or more files of a film, or episodes in order
     */
    public record Title(
            String key, boolean series, String name, int year, MediaWork work, List<Part> parts) {
        public SortedMap<Integer, List<Part>> seasons() {
            SortedMap<Integer, List<Part>> result = new TreeMap<>();
            for (Part part : parts)
                result.computeIfAbsent(part.season(), unused -> new ArrayList<>()).add(part);
            return result;
        }
    }

    private final Recognized recognized;
    private final Function<Video, MediaName> names;

    public Titles(Recognized recognized, Function<Video, MediaName> names) {
        this.recognized = recognized;
        this.names = names;
    }

    /** Keeps the order of the first video of each title. */
    public List<Title> group(List<Video> videos) {
        Map<String, List<Part>> groups = new LinkedHashMap<>();
        for (Video video : videos) {
            MediaName name = names.apply(video);
            MediaWork.Episode episode = episode(video.uri(), name);
            groups.computeIfAbsent(key(video, name), unused -> new ArrayList<>())
                    .add(new Part(video, name, episode));
        }
        List<Title> result = new ArrayList<>();
        groups.forEach((key, parts) -> result.add(title(key, parts)));
        return result;
    }

    /** Null if there is no such title any more. */
    public Title find(String key, List<Video> videos) {
        List<Video> found = new ArrayList<>();
        for (Video video : videos) if (key(video, names.apply(video)).equals(key)) found.add(video);
        return found.isEmpty() ? null : group(found).get(0);
    }

    private MediaWork.Episode episode(String uri, MediaName name) {
        Recognized.Link link = recognized.link(uri);
        MediaWork work = recognized.work(uri);
        if (work != null && work.ref().kind() == MediaWork.Kind.MOVIE) return null;
        if (work == null && name.kind() != MediaName.Kind.SERIES) return null;
        int season = link != null && link.ref() != null ? link.season() : name.season();
        int number = link != null && link.ref() != null ? link.episode() : name.episode();
        MediaWork.Episode known =
                work == null ? null : recognized.episode(work.ref(), season, number);
        return known != null
                ? known
                : new MediaWork.Episode(Math.max(0, season), number, name.detail(), "", "");
    }

    public String key(Video video) {
        return key(video, names.apply(video));
    }

    private String key(Video video, MediaName name) {
        MediaWork work = recognized.work(video.uri());
        if (work != null)
            return work.ref().origin() + " " + work.ref().kind() + " " + work.ref().id();
        return name.kind() == MediaName.Kind.SERIES && !name.key().isEmpty()
                ? name.key()
                : "v " + video.uri();
    }

    private Title title(String key, List<Part> parts) {
        Part first = parts.get(0);
        MediaWork work = recognized.work(first.video().uri());
        boolean series = first.episode() != null;
        List<Part> sorted = new ArrayList<>(parts);
        if (series)
            sorted.sort(Comparator.comparingInt(Part::season).thenComparingInt(Part::number));
        String name = work != null ? work.title() : first.name().title();
        return new Title(
                key,
                series,
                name.isEmpty() ? first.video().title() : name,
                work != null && work.year() > 0 ? work.year() : first.name().year(),
                work,
                sorted);
    }
}
