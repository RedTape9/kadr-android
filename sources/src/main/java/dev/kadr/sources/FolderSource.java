package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.util.*;

/** Plain files in folders. Ids are encoded paths, those of folders end with a slash. */
abstract class FolderSource implements Source {
    private record Listing(String folder, List<Entry> entries) {}

    private volatile Listing last;

    /** Entries in any order. */
    abstract List<Entry> read(String folder, Task task) throws SourceException;

    /** Without looking for subtitles. */
    abstract Location file(String id);

    public final List<Entry> list(String folder, Task task) throws SourceException {
        List<Entry> entries = new ArrayList<>(read(folder, task));
        Files.sort(entries);
        last = new Listing(folder, entries);
        return entries;
    }

    public final Location locate(String id, Task task) throws SourceException {
        List<Location> subtitles = new ArrayList<>();
        for (Entry entry : Files.subtitles(Paths.decode(Paths.name(id)), siblings(id, task)))
            subtitles.add(file(entry.id()));
        return file(id).with(subtitles);
    }

    private List<Entry> siblings(String id, Task task) throws SourceException {
        String folder = Paths.parent(id);
        Listing known = last;
        if (known != null && known.folder.equals(folder)) return known.entries;
        try {
            return list(folder, task);
        } catch (SourceException failure) {
            // The video itself may still be readable; if not, playing it shows the reason.
            if (failure.reason() == SourceException.Reason.CANCELLED) throw failure;
            return List.of();
        }
    }
}
