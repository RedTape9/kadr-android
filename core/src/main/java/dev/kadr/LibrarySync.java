package dev.kadr;

import java.util.*;
import java.util.function.Consumer;

/**
 * Videos with addresses that work on every device, how far they were watched, favourites and
 * bookmarks. Files of one device have no meaning on another one.
 */
public final class LibrarySync implements SyncPart {
    private static final String VIDEO = "video", PROGRESS = "progress", FAVORITE = "favorite", MARKS = "marks";
    private static final int MOST_MARKS = 10_000;
    private final Library library;
    private final MediaFiles files;
    private final Consumer<String> forget;

    /**
     * @param forget removes a video with everything that belongs to it
     */
    public LibrarySync(Library library, MediaFiles files, Consumer<String> forget) {
        this.library = library;
        this.files = files;
        this.forget = forget;
    }

    /** Whether the address leads to the same video everywhere. */
    static boolean portable(String uri) {
        return LibraryBackup.allowed(uri) && !uri.startsWith("content:");
    }

    @Override
    public Set<String> types() {
        return Set.of(VIDEO, PROGRESS, FAVORITE, MARKS);
    }

    @Override
    public Content collect() {
        List<SyncItem> items = new ArrayList<>();
        List<Video> videos = library.list("", false);
        // The least recent first, as they are added elsewhere.
        Collections.reverse(videos);
        for (Video video : videos) {
            String uri = video.uri();
            if (!portable(uri)) continue;
            items.add(new SyncItem(VIDEO, uri, video.title()));
            boolean watched = files.get(uri).watched();
            // A length alone says nothing about watching.
            if (video.position() > 0 || watched)
                items.add(
                        new SyncItem(
                                PROGRESS,
                                uri,
                                Arrays.asList(video.position(), video.duration(), watched)));
            if (video.favorite()) items.add(new SyncItem(FAVORITE, uri, true));
            if (!video.marks().isEmpty()) items.add(new SyncItem(MARKS, uri, video.marks()));
        }
        return new Content(items, library.ready());
    }

    @Override
    public void apply(List<SyncItem> changed, List<SyncItem> removed) {
        Map<String, String> added = new LinkedHashMap<>();
        for (SyncItem item : changed)
            if (item.type().equals(VIDEO) && portable(item.id()))
                added.put(item.id(), title(Json.string(item.data())));
        library.addAll(added);
        for (SyncItem item : changed) if (library.get(item.id()) != null) change(item);
        for (SyncItem item : removed) if (library.get(item.id()) != null) undo(item);
        for (SyncItem item : removed) if (item.type().equals(VIDEO)) forget.accept(item.id());
    }

    private static String title(String text) {
        return text.length() > 1000 ? text.substring(0, 1000) : text;
    }

    private void change(SyncItem item) {
        switch (item.type()) {
            case PROGRESS -> {
                List<?> state = Json.list(item.data());
                if (state.size() != 3) return;
                library.progress(
                        item.id(),
                        Math.max(0, Json.number(state.get(0))),
                        Math.max(0, Json.number(state.get(1))));
                if (Json.flag(state.get(2))) files.finished(item.id());
            }
            case FAVORITE -> star(item.id(), true);
            case MARKS -> {
                Set<Long> wanted = new TreeSet<>();
                for (Object time : Json.list(item.data()))
                    if (Json.number(time) >= 0 && wanted.size() < MOST_MARKS)
                        wanted.add(Json.number(time));
                marks(item.id(), wanted);
            }
            default -> {}
        }
    }

    private void undo(SyncItem item) {
        switch (item.type()) {
            case PROGRESS ->
                    library.progress(item.id(), 0, library.get(item.id()).duration());
            case FAVORITE -> star(item.id(), false);
            case MARKS -> marks(item.id(), Set.of());
            default -> {}
        }
    }

    private void star(String uri, boolean wanted) {
        if (library.get(uri).favorite() != wanted) library.star(uri);
    }

    private void marks(String uri, Set<Long> wanted) {
        Set<Long> differing = new TreeSet<>(library.get(uri).marks());
        for (long time : wanted) if (!differing.remove(time)) differing.add(time);
        for (long time : differing) library.mark(uri, time);
    }
}
