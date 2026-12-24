package dev.kadr;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Selects and orders what the library shows. */
public final class Catalog {
    /**
     * A folder in the folder view.
     *
     * @param path below the folder, separated by "/"; empty for the folder itself
     */
    public record Place(String folder, String path) {
        public static final Place ROOT = new Place("", "");

        public Place parent() {
            if (path.isEmpty()) return ROOT;
            int slash = path.lastIndexOf('/');
            return new Place(folder, slash < 0 ? "" : path.substring(0, slash));
        }
    }

    /**
     * @param videos how many it contains, including subfolders
     */
    public record Directory(Place place, String name, int videos) {}

    /** What a place contains directly. */
    public record Listing(List<Directory> directories, List<Video> videos) {}

    private final Library library;
    private final MediaFiles files;

    public Catalog(Library library, MediaFiles files) {
        this.library = library;
        this.files = files;
    }

    /**
     * @param title how a video is called on the screen
     */
    public List<Video> find(
            String query, Filter filter, Sort sort, Function<Video, String> title) {
        List<Video> result =
                library.list(query, false).stream()
                        .filter(video -> filter.matches(video, files.get(video.uri())))
                        .collect(Collectors.toList());
        if (sort == Sort.TITLE)
            result.sort(Comparator.comparing(title, String.CASE_INSENSITIVE_ORDER));
        if (sort == Sort.DURATION) result.sort(Comparator.comparingLong(Video::duration).reversed());
        return result;
    }

    /** Started videos, the most recent first. */
    public List<Video> started(int limit) {
        return library.list("", false).stream()
                .filter(video -> video.position() > 0 && !files.get(video.uri()).missing())
                .limit(limit)
                .collect(Collectors.toList());
    }

    /** Videos nobody has opened yet, the newest first. */
    public List<Video> added(int limit) {
        return library.list("", false).stream()
                .filter(video -> isNew(video, files.get(video.uri())))
                .sorted(
                        Comparator.comparingLong((Video v) -> files.get(v.uri()).added())
                                .reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    private static boolean isNew(Video video, MediaFile file) {
        return file.added() > 0
                && !file.missing()
                && Filter.progress(video, file) == Filter.Progress.UNSEEN;
    }

    /** Splits a selection of videos by folder; keeps its order. */
    public Listing list(Place place, List<Video> selection) {
        Map<Place, Integer> counts = new HashMap<>();
        List<Video> here = new ArrayList<>();
        for (Video video : selection) {
            MediaFile file = files.get(video.uri());
            Place home =
                    files.folder(file.folder()) == null
                            ? Place.ROOT
                            : new Place(file.folder(), file.path());
            if (home.equals(place)) here.add(video);
            else {
                Place child = below(place, home);
                if (child != null) counts.merge(child, 1, Integer::sum);
            }
        }
        List<Directory> directories = new ArrayList<>();
        counts.forEach(
                (child, count) -> directories.add(new Directory(child, name(child), count)));
        directories.sort(Comparator.comparing(Directory::name, String.CASE_INSENSITIVE_ORDER));
        return new Listing(directories, here);
    }

    public String name(Place place) {
        if (!place.path().isEmpty())
            return place.path().substring(place.path().lastIndexOf('/') + 1);
        MediaFolder folder = files.folder(place.folder());
        return folder == null ? "" : folder.name();
    }

    /** The direct child of a place on the way to one of its videos, or null. */
    private static Place below(Place place, Place home) {
        if (place.equals(Place.ROOT)) return new Place(home.folder(), "");
        if (!place.folder().equals(home.folder())) return null;
        String prefix = place.path().isEmpty() ? "" : place.path() + "/";
        if (!home.path().startsWith(prefix)) return null;
        int end = home.path().indexOf('/', prefix.length());
        return new Place(home.folder(), end < 0 ? home.path() : home.path().substring(0, end));
    }
}
