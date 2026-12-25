package dev.kadr;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Finds what lies beside a video, by the naming rules other media centres use as well. Confined to
 * one thread.
 */
public final class Companions {
    public interface Store {
        void saveSides(String folder, List<SideFile> sides);
    }

    private static final List<String> POSTERS = Arrays.asList("poster", "folder", "cover", "movie");
    private final Store store;
    private final Map<String, Map<String, List<SideFile>>> folders = new HashMap<>();
    private final Map<String, Set<SideFile>> known = new HashMap<>();

    public Companions(Store store) {
        this.store = store;
    }

    public void load(Map<String, List<SideFile>> saved) {
        saved.forEach(this::put);
    }

    private void put(String folder, List<SideFile> sides) {
        known.put(folder, new HashSet<>(sides));
        folders.put(folder, sides.stream().collect(Collectors.groupingBy(SideFile::path)));
    }

    /** Returns whether anything is different now. */
    public boolean scanned(FolderScan scan) {
        String folder = scan.folder().uri();
        if (!scan.complete()
                || known.getOrDefault(folder, Set.of()).equals(new HashSet<>(scan.sides())))
            return false;
        put(folder, scan.sides());
        store.saveSides(folder, scan.sides());
        return true;
    }

    public void forget(String folder) {
        folders.remove(folder);
        known.remove(folder);
    }

    private List<SideFile> beside(String folder, String path) {
        return folders.getOrDefault(folder, Map.of()).getOrDefault(path, List.of());
    }

    /**
     * Subtitles named like the video, also with a language or note behind the name, and those in
     * a subfolder for subtitles.
     */
    public List<SideFile> subtitles(String title, MediaFile file) {
        String stem = SideFile.stem(title);
        List<SideFile> result = new ArrayList<>();
        if (file.folder().isEmpty()) return result;
        List<String> places = new ArrayList<>(List.of(file.path()));
        for (String path : folders.getOrDefault(file.folder(), Map.of()).keySet())
            if (parent(path).equals(file.path())
                    && !path.isEmpty()
                    && last(path).matches("(?i)subs?|subtitles?|untertitel")) places.add(path);
        for (String place : places)
            for (SideFile side : beside(file.folder(), place))
                if (side.subtitle() && belongs(side.name(), stem)) result.add(side);
        result.sort(Comparator.comparing(SideFile::name));
        return result;
    }

    private static boolean belongs(String name, String stem) {
        String own = SideFile.stem(name);
        return own.equals(stem)
                || own.startsWith(stem) && ".-_ ([".indexOf(own.charAt(stem.length())) >= 0;
    }

    /**
     * @param alone whether the folder holds no other film, so that files for all of it count
     */
    public SideFile description(String title, MediaFile file, boolean alone) {
        String stem = SideFile.stem(title);
        SideFile general = null;
        for (SideFile side : beside(file.folder(), file.path())) {
            if (!side.description()) continue;
            String own = SideFile.stem(side.name());
            if (own.equals(stem)) return side;
            if (alone && own.equals("movie")) general = side;
        }
        return general;
    }

    /** Looks beside the episode and above it. */
    public SideFile series(MediaFile file) {
        for (String path = file.path(); path != null; path = path.isEmpty() ? null : parent(path))
            for (SideFile side : beside(file.folder(), path))
                if (side.name().equalsIgnoreCase("tvshow.nfo")) return side;
        return null;
    }

    public SideFile poster(String title, MediaFile file, boolean alone) {
        List<String> own = List.of(SideFile.stem(title) + "-poster", SideFile.stem(title));
        SideFile found = picture(file.folder(), file.path(), own);
        return found == null && alone ? picture(file.folder(), file.path(), POSTERS) : found;
    }

    /** The poster of a whole series: beside the description, or above a folder of a season. */
    public SideFile seriesPoster(MediaFile file) {
        SideFile description = series(file);
        String path = file.path();
        if (description != null) path = description.path();
        else if (MediaName.season(last(path)) >= 0) path = parent(path);
        else if (path.isEmpty()) return null; // Such a picture belongs to the whole collection.
        return picture(file.folder(), path, POSTERS);
    }

    private SideFile picture(String folder, String path, List<String> names) {
        for (String name : names)
            for (SideFile side : beside(folder, path))
                if (side.picture() && SideFile.stem(side.name()).equals(name)) return side;
        return null;
    }

    static String parent(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    static String last(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
