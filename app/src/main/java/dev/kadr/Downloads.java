package dev.kadr;

import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Copies videos to the device, one after the other. {@link DownloadHost} keeps the app alive
 * meanwhile. Used on the main thread, where results arrive as well.
 */
final class Downloads {
    /** Whether the network in use may be used for downloads. */
    static final Setting<Boolean> WIFI_ONLY = Setting.toggle("download.wifi", true);

    private static final long SAVED_EVERY = 1000;

    /** What is happening right now. */
    record Progress(long id, String title, long done, long size) {}

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Database database;
    private final Origins origins;
    private final Library library;
    private final Executor queue;
    private final Executor worker;
    final DownloadFolder folder;
    private final List<Runnable> watchers = new ArrayList<>();
    private Progress progress;
    private Task running;
    private long current;
    private Runnable stopped;

    /**
     * @param queue runs short changes in order
     * @param worker runs one download at a time
     */
    Downloads(
            Database database,
            Origins origins,
            Library library,
            DownloadFolder folder,
            Executor queue,
            Executor worker) {
        this.database = database;
        this.origins = origins;
        this.library = library;
        this.folder = folder;
        this.queue = queue;
        this.worker = worker;
    }

    private SQLiteDatabase db() {
        return database.getWritableDatabase();
    }

    void watch(Runnable watcher) {
        watchers.add(watcher);
    }

    void unwatch(Runnable watcher) {
        watchers.remove(watcher);
    }

    private void changed() {
        for (Runnable watcher : new ArrayList<>(watchers)) watcher.run();
    }

    void list(Consumer<List<Download>> result) {
        change(DownloadQueue::list, result);
    }

    private <T> void change(
            java.util.function.Function<DownloadQueue, T> change, Consumer<T> result) {
        queue.execute(
                () -> {
                    try {
                        T value = change.apply(new DownloadQueue(db()));
                        main.post(() -> result.accept(value));
                    } catch (RuntimeException failure) {
                        report(failure);
                    }
                });
    }

    /**
     * @param source see {@link Origins}
     */
    void add(String source, String title, Runnable done) {
        change(
                queue -> {
                    queue.add(source, title);
                    return true;
                },
                added -> {
                    changed();
                    done.run();
                });
    }

    /** Takes over the queue from a backup. */
    void restore(Object data, boolean replace) {
        change(
                queue -> {
                    NetworkArchive.restoreDownloads(queue, data, replace, folder::exists);
                    return true;
                },
                restored -> changed());
    }

    void state(Download download, Download.State state, Runnable done) {
        change(
                queue -> {
                    queue.state(download.id(), state);
                    return true;
                },
                stored -> {
                    // Only now, so that it is not taken up again at once.
                    if (state != Download.State.WAITING) interrupt(download.id());
                    changed();
                    done.run();
                });
    }

    private void interrupt(long id) {
        if (running != null && current == id) running.cancel();
    }

    void remove(Download download, boolean file) {
        change(
                queue -> {
                    Download last = queue.find(download.id());
                    queue.remove(download.id());
                    return last == null ? download : last;
                },
                last -> {
                    interrupt(last.id());
                    // After the transfer has let go of the file.
                    if (file) worker.execute(() -> folder.delete(last.file()));
                    if (file) library.remove(last.file());
                    changed();
                });
    }

    boolean working() {
        return stopped != null;
    }

    /** Null while nothing is being copied. */
    Progress progress() {
        return progress;
    }

    /**
     * Works through the queue.
     *
     * @param stopped called once, when nothing is left to do or after {@link #stop}
     */
    void start(Runnable stopped) {
        if (this.stopped != null || !folder.chosen()) {
            stopped.run();
            return;
        }
        this.stopped = stopped;
        next();
    }

    /** What has not been copied yet waits for the next start. */
    void stop() {
        Runnable listener = stopped;
        stopped = null;
        progress = null;
        if (running != null) running.cancel();
        running = null;
        if (listener != null) listener.run();
        changed();
    }

    private void next() {
        Task task = running = new Task();
        change(
                DownloadQueue::next,
                download -> {
                    if (running != task || stopped == null) return;
                    if (download == null) {
                        stop();
                        return;
                    }
                    current = download.id();
                    String target = folder.address();
                    show(download, download.done(), download.size());
                    worker.execute(() -> copy(download, target, task));
                });
    }

    private void show(Download download, long done, long size) {
        progress = new Progress(download.id(), download.title(), done, size);
        changed();
    }

    /** Runs on the worker. */
    private void copy(Download download, String target, Task task) {
        DownloadQueue queue = null;
        String file = download.file();
        Reason reason = null;
        try {
            queue = new DownloadQueue(db());
            task.check();
            Location location = origins.locate(download.source(), task);
            String version = download.version();
            if (!folder.exists(file)) {
                file = folder.create(target, name(download, location));
                version = "";
                queue.file(download.id(), file);
            }
            Saver saver = new Saver(download, task, queue);
            new Transfer(location.content(), folder.target(file), version, saver).run(task);
            saver.save();
            file = folder.finish(file, name(download, location));
            queue.file(download.id(), file);
            queue.complete(download.id());
        } catch (IOException failure) {
            reason =
                    failure instanceof java.io.FileNotFoundException && !task.cancelled()
                            ? Reason.STORAGE
                            : SourceException.of(failure, task).reason();
        } catch (RuntimeException failure) {
            report(failure);
            reason = Reason.STORAGE;
        }
        // A cancelled one keeps the state that somebody else has chosen.
        if (reason != null && reason != Reason.CANCELLED && queue != null)
            queue.fail(download.id(), reason);
        // Removed while it was being copied.
        if (reason != null && queue != null && queue.find(download.id()) == null) folder.delete(file);
        String copied = reason == null ? file : null;
        main.post(() -> finished(download, copied, task));
    }

    private void finished(Download download, String file, Task task) {
        if (file != null) library.add(file, download.title());
        if (running != task) return;
        progress = null;
        changed();
        next();
    }

    /** The title says more than most names on servers, but only the name knows the format. */
    private static String name(Download download, Location location) {
        String name = location.name(), title = download.title();
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? "" : name.substring(dot);
        return title.endsWith(extension) ? title : title + extension;
    }

    /** Stores the progress now and then, because the version decides whether a part is usable. */
    private final class Saver implements Transfer.Listener {
        private final Download download;
        private final Task task;
        private final DownloadQueue queue;
        private long saved, done, size = -1;
        private String version = "";

        Saver(Download download, Task task, DownloadQueue queue) {
            this.download = download;
            this.task = task;
            this.queue = queue;
        }

        public void progress(long done, long size, String version) {
            boolean other = !version.equals(this.version);
            this.done = done;
            this.size = size;
            this.version = version;
            long now = System.nanoTime() / 1_000_000;
            if (!other && now - saved < SAVED_EVERY) return;
            saved = now;
            save();
            main.post(
                    () -> {
                        if (running == task && !task.cancelled()) show(download, done, size);
                    });
        }

        void save() {
            queue.progress(download.id(), done, size, version);
        }
    }

    /** Leaves out the message, which may contain private addresses. */
    private static void report(RuntimeException failure) {
        Log.w("Kadr", "Download failed: " + failure.getClass().getSimpleName());
    }
}
