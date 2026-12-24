package dev.kadr;

import java.util.*;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/**
 * Knows where the videos of the library come from and whether they are still there. Writes every
 * change through to its store. Confined to one thread.
 */
public final class MediaFiles implements Library.Listener {
    public interface Store {
        /** Inserts or replaces what is known about videos of the library. */
        void saveFiles(Map<String, MediaFile> files);

        void saveFolder(MediaFolder folder);

        /** Also forgets what was ignored in the folder. */
        void deleteFolder(String uri);

        void ignore(String uri, String folder);

        void clearIgnored(String folder);
    }

    private final Store store;
    private final LongSupplier clock;
    private final Map<String, MediaFile> files = new HashMap<>();
    private final Map<String, MediaFolder> folders = new LinkedHashMap<>();
    // Removed from the library although they are still in their folder: video and folder.
    private final Map<String, String> ignored = new HashMap<>();

    public MediaFiles(Store store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    public void load(
            Map<String, MediaFile> files, List<MediaFolder> folders, Map<String, String> ignored) {
        this.files.putAll(files);
        for (MediaFolder folder : folders) this.folders.put(folder.uri(), folder);
        this.ignored.putAll(ignored);
    }

    public MediaFile get(String uri) {
        return files.getOrDefault(uri, MediaFile.UNKNOWN);
    }

    public List<MediaFolder> folders() {
        return folders.values().stream()
                .sorted(Comparator.comparing(MediaFolder::name, String.CASE_INSENSITIVE_ORDER))
                .collect(Collectors.toList());
    }

    public MediaFolder folder(String uri) {
        return folders.get(uri);
    }

    public Set<String> in(String folder) {
        return files.entrySet().stream()
                .filter(entry -> entry.getValue().folder().equals(folder))
                .map(Map.Entry::getKey)
                .collect(Collectors.toSet());
    }

    /** Lets the next scan bring back what was removed from the library before. */
    public void welcome(MediaFolder folder) {
        ignored.values().removeIf(folder.uri()::equals);
        folders.put(folder.uri(), folder);
        store.saveFolder(folder);
        store.clearIgnored(folder.uri());
    }

    /** Forgets the folder; its videos have to be removed from the library separately. */
    public void leave(String folder) {
        if (folders.remove(folder) == null) return;
        ignored.values().removeIf(folder::equals);
        store.deleteFolder(folder);
    }

    /** Forgets all folders, so that removing their videos is not remembered. */
    void clear() {
        for (String folder : new ArrayList<>(folders.keySet())) leave(folder);
    }

    /** Takes over folders and files from a backup and completes what is already known. */
    void restore(List<MediaFolder> saved, Map<String, MediaFile> known) {
        for (MediaFolder folder : saved)
            if (folders.putIfAbsent(folder.uri(), folder) == null) store.saveFolder(folder);
        Map<String, MediaFile> changes = new HashMap<>();
        known.forEach(
                (uri, file) -> {
                    MediaFile present = get(uri);
                    boolean placed = !present.folder().isEmpty();
                    boolean measured = present.width() > 0;
                    change(
                            changes,
                            uri,
                            new MediaFile(
                                    file.added() > 0 ? file.added() : present.added(),
                                    placed ? present.folder() : folder(file),
                                    placed ? present.path() : file.path(),
                                    measured ? present.width() : file.width(),
                                    measured ? present.height() : file.height(),
                                    present.missing(),
                                    present.watched() || file.watched()));
                });
        save(changes);
    }

    private String folder(MediaFile file) {
        return folders.containsKey(file.folder()) ? file.folder() : "";
    }

    /**
     * Brings the library in line with a folder: adds what is new and marks what is gone.
     *
     * @return the number of videos added
     */
    public int scanned(FolderScan scan, Library library) {
        String folder = scan.folder().uri();
        if (!folders.containsKey(folder)) return 0;
        if (!scan.folder().equals(folders.put(folder, scan.folder())))
            store.saveFolder(scan.folder());
        Map<String, String> added = new LinkedHashMap<>();
        Map<String, FolderScan.Item> found = new HashMap<>();
        for (FolderScan.Item item : scan.files()) {
            if (ignored.containsKey(item.uri())) continue;
            found.put(item.uri(), item);
            if (library.get(item.uri()) == null) added.put(item.uri(), item.title());
        }
        library.addAll(added);
        Map<String, MediaFile> changes = new HashMap<>();
        found.forEach(
                (uri, item) ->
                        change(
                                changes,
                                uri,
                                get(uri).withPlace(folder, item.path()).withMissing(false)));
        if (scan.complete() || !scan.folder().available())
            for (String uri : in(folder))
                if (!found.containsKey(uri)) change(changes, uri, get(uri).withMissing(true));
        save(changes);
        return added.size();
    }

    /** Records the result of looking for videos that were not found through a folder. */
    public void checked(Map<String, Boolean> missing) {
        Map<String, MediaFile> changes = new HashMap<>();
        missing.forEach((uri, gone) -> change(changes, uri, get(uri).withMissing(gone)));
        save(changes);
    }

    public void examined(String uri, int width, int height) {
        Map<String, MediaFile> changes = new HashMap<>();
        change(changes, uri, get(uri).withSize(width, height));
        save(changes);
    }

    private void change(Map<String, MediaFile> changes, String uri, MediaFile changed) {
        if (!changed.equals(files.put(uri, changed))) changes.put(uri, changed);
    }

    private void save(Map<String, MediaFile> changes) {
        if (!changes.isEmpty()) store.saveFiles(changes);
    }

    @Override
    public void added(Collection<String> uris) {
        long now = clock.getAsLong();
        Map<String, MediaFile> changes = new HashMap<>();
        for (String uri : uris) change(changes, uri, get(uri).withAdded(now));
        save(changes);
    }

    @Override
    public void finished(String uri) {
        Map<String, MediaFile> changes = new HashMap<>();
        change(changes, uri, get(uri).withWatched(true));
        save(changes);
    }

    @Override
    public void removed(String uri) {
        MediaFile file = files.remove(uri);
        if (file == null || !folders.containsKey(file.folder())) return;
        ignored.put(uri, file.folder());
        store.ignore(uri, file.folder());
    }
}
