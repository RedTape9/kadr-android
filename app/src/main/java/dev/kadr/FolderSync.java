package dev.kadr;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** Keeps the library in line with its folders. Used on the main thread, reads in the background. */
final class FolderSync {
    private static final int BATCH = 20;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Kadr app;
    private final Executor scans, details;
    private final Documents documents;
    private final List<Runnable> listeners = new ArrayList<>();
    private boolean started, examining;
    private int running;

    /**
     * @param scans runs one task at a time
     * @param details runs the slow examination of single files, one at a time
     */
    FolderSync(Kadr app, Executor scans, Executor details) {
        this.app = app;
        this.scans = scans;
        this.details = details;
        documents = new Documents(app.getContentResolver());
    }

    void listen(Runnable listener) {
        listeners.add(listener);
    }

    void unlisten(Runnable listener) {
        listeners.remove(listener);
    }

    private void changed() {
        new ArrayList<>(listeners).forEach(Runnable::run);
    }

    boolean running() {
        return running > 0;
    }

    /** Refreshes once per run of the app. */
    void start() {
        if (started) return;
        started = true;
        refresh();
    }

    void refresh() {
        app.library.whenReady(
                () -> {
                    if (running()) return;
                    for (MediaFolder folder : app.files.folders()) scan(folder, added -> {});
                    checkSingleFiles();
                });
    }

    /**
     * Adds a folder to the library.
     *
     * @param done receives the number of new videos, or -1 if the folder could not be read
     */
    void add(Uri tree, Consumer<Integer> done) {
        app.library.whenReady(
                () -> {
                    MediaFolder folder = new MediaFolder(tree.toString(), "", true);
                    app.files.welcome(folder);
                    scan(folder, done);
                });
    }

    /** Removes a folder and its videos from the library; the files stay. */
    void leave(MediaFolder folder) {
        Set<String> videos = app.files.in(folder.uri());
        app.files.leave(folder.uri());
        app.metadata.left(folder.uri());
        videos.forEach(app::forget);
        documents.release(Uri.parse(folder.uri()));
        changed();
    }

    private void scan(MediaFolder folder, Consumer<Integer> done) {
        begin();
        scans.execute(
                () -> {
                    FolderScan scan = documents.scan(folder);
                    main.post(
                            () -> {
                                int added = app.files.scanned(scan, app.library);
                                app.metadata.scanned(scan);
                                end();
                                done.accept(scan.folder().available() ? added : -1);
                            });
                });
    }

    private void checkSingleFiles() {
        List<String> uris =
                app.library.list("", false).stream()
                        .map(Video::uri)
                        .filter(uri -> local(uri) && app.files.get(uri).folder().isEmpty())
                        .collect(Collectors.toList());
        begin();
        scans.execute(
                () -> {
                    Map<String, Boolean> missing = new HashMap<>();
                    for (String uri : uris) missing.put(uri, !documents.exists(Uri.parse(uri)));
                    main.post(
                            () -> {
                                missing.keySet().removeIf(uri -> app.library.get(uri) == null);
                                app.files.checked(missing);
                                end();
                            });
                });
    }

    private void begin() {
        if (running++ == 0) changed();
    }

    private void end() {
        running--;
        changed();
        if (running()) return;
        app.metadata.refresh();
        examine();
    }

    private static boolean local(String uri) {
        return uri.startsWith("content://");
    }

    /** Reads length and resolution of a few videos that were never examined, then of the next. */
    private void examine() {
        if (examining) return;
        List<String> next =
                app.library.list("", false).stream()
                        .map(Video::uri)
                        .filter(
                                uri -> {
                                    MediaFile file = app.files.get(uri);
                                    return local(uri) && file.width() == 0 && !file.missing();
                                })
                        .limit(BATCH)
                        .collect(Collectors.toList());
        if (next.isEmpty()) return;
        examining = true;
        details.execute(
                () -> {
                    Map<String, FileDetails> read = new LinkedHashMap<>();
                    for (String uri : next) read.put(uri, FileDetails.read(app, Uri.parse(uri)));
                    main.post(
                            () -> {
                                read.forEach(this::examined);
                                examining = false;
                                changed();
                                examine();
                            });
                });
    }

    private void examined(String uri, FileDetails found) {
        if (app.library.get(uri) == null) return;
        app.files.examined(uri, found.width(), found.height());
        app.library.length(uri, found.length());
    }
}
