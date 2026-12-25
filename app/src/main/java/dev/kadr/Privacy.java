package dev.kadr;

import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.webkit.MimeTypeMap;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.function.*;

/** The private area: its videos, its files and whether it is open right now. */
final class Privacy {
    enum Result {
        DONE,
        NO_SPACE,
        FAILED
    }

    private static final String SEALED = ".kdr", UNFINISHED = ".part";
    private static final long RESERVE = 64L << 20, CHOOSING = 120_000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Workers.single();
    private final Kadr app;
    private final File folder;
    final PrivateVideos videos;
    private volatile boolean unlocked;
    private volatile long until;
    private boolean expecting;

    Privacy(Kadr app, SecretStore secrets) {
        this.app = app;
        folder = new File(app.getNoBackupFilesDir(), "private");
        videos = new PrivateVideos(new PrivateStore(app, secrets));
    }

    /** Blocks. Afterwards {@link PrivateVideos#ready} tells whether it worked. */
    void load() {
        try {
            videos.load();
        } catch (IOException | RuntimeException unreadable) {
            android.util.Log.w("Kadr", "Private list is unreadable");
            return;
        }
        // What an interrupted import has left behind.
        File[] files = folder.listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            boolean known =
                    name.endsWith(SEALED)
                            && videos.get(name.substring(0, name.length() - SEALED.length()))
                                    != null;
            if (!known) file.delete();
        }
    }

    boolean unlocked() {
        return unlocked && (until == 0 || SystemClock.elapsedRealtime() < until);
    }

    void unlock() {
        unlocked = true;
        until = 0;
    }

    /** Choosing files leads out of the app; coming back soon does not need the PIN again. */
    void expect() {
        expecting = true;
    }

    /** The app is out of sight, or the area was left. */
    void lock() {
        if (expecting) until = SystemClock.elapsedRealtime() + CHOOSING;
        else unlocked = false;
        expecting = false;
    }

    /** The app is visible again. */
    void returned() {
        unlocked = unlocked();
        until = 0;
    }

    String address(PrivateVideos.Entry entry) {
        return entry.sealed()
                ? PrivateProvider.uri(app, entry.id()).toString()
                : entry.source();
    }

    /** Whether nothing about this address may leave the private area. */
    boolean secret(String uri) {
        return uri != null
                && (PrivateProvider.id(app, uri) != null || videos.excludes(uri));
    }

    String title(String uri) {
        for (PrivateVideos.Entry entry : videos.all())
            if (address(entry).equals(uri)) return entry.title();
        return app.getString(R.string.video);
    }

    private File file(String id) {
        return new File(folder, id + SEALED);
    }

    SealedFile open(String id) throws IOException {
        PrivateVideos.Entry entry = id == null ? null : videos.get(id);
        if (entry == null || !entry.sealed()) throw new FileNotFoundException();
        return new SealedFile(
                FileChannel.open(file(id).toPath(), StandardOpenOption.READ), entry.key());
    }

    private <T> void work(Supplier<T> slow, Consumer<T> done) {
        worker.execute(
                () -> {
                    T result = slow.get();
                    main.post(() -> done.accept(result));
                });
    }

    /** Only takes a video out of everything this app shows. */
    void hide(String source, String title, Consumer<Result> done) {
        work(
                () -> {
                    String id = UUID.randomUUID().toString();
                    return add(PrivateVideos.Entry.hidden(id, source, title, size(source)));
                },
                result -> finish(source, result, done));
    }

    /** Makes an encrypted copy and reads it again completely before it counts. */
    void seal(String source, String title, IntConsumer percent, Consumer<Result> done) {
        work(() -> copy(source, title, percent), result -> finish(source, result, done));
    }

    private void finish(String source, Result result, Consumer<Result> done) {
        if (result == Result.DONE) app.forget(source);
        done.accept(result);
    }

    private Result add(PrivateVideos.Entry entry) {
        try {
            videos.add(entry);
            return Result.DONE;
        } catch (IllegalStateException unprotected) {
            return Result.FAILED;
        }
    }

    private long size(String source) {
        try (var file =
                app.getContentResolver().openAssetFileDescriptor(Uri.parse(source), "r")) {
            return file == null ? 0 : Math.max(0, file.getLength());
        } catch (IOException | RuntimeException unreadable) {
            return 0;
        }
    }

    private Result copy(String source, String title, IntConsumer percent) {
        long size = size(source);
        folder.mkdirs();
        if (folder.getUsableSpace() < size + RESERVE) return Result.NO_SPACE;
        String id = UUID.randomUUID().toString();
        File unfinished = new File(folder, id + UNFINISHED);
        byte[] key = SealedFile.newKey();
        // Writing is the first half of the work and checking the second.
        IntConsumer progress = share -> main.post(() -> percent.accept(share));
        try {
            byte[] expected;
            try (InputStream in = app.getContentResolver().openInputStream(Uri.parse(source));
                    FileOutputStream out = new FileOutputStream(unfinished)) {
                if (in == null) throw new FileNotFoundException();
                expected = SealedFile.write(in, out, key, steps(size, 0, progress));
                out.getFD().sync();
            }
            long length;
            try (SealedFile sealed =
                    new SealedFile(
                            FileChannel.open(unfinished.toPath(), StandardOpenOption.READ), key)) {
                length = sealed.length();
                byte[] actual = sealed.copy(new Nowhere(), steps(length, 50, progress));
                if (!Arrays.equals(expected, actual)) throw new IOException("Copy differs");
            }
            if (!unfinished.renameTo(file(id))) throw new IOException("Not renamed");
            Result result = add(PrivateVideos.Entry.sealed(id, source, title, length, key));
            if (result != Result.DONE) file(id).delete();
            return result;
        } catch (IOException | RuntimeException failed) {
            unfinished.delete();
            boolean full = folder.getUsableSpace() < RESERVE / 2;
            return full ? Result.NO_SPACE : Result.FAILED;
        }
    }

    /** Reports whole percents only. */
    private static LongConsumer steps(long size, int from, IntConsumer progress) {
        int[] last = {-1};
        return done -> {
            int share = from + (size <= 0 ? 0 : (int) Math.min(50, done * 50 / size));
            if (share != last[0]) progress.accept(last[0] = share);
        };
    }

    private static final class Nowhere extends OutputStream {
        @Override
        public void write(int value) {}

        @Override
        public void write(byte[] data, int start, int count) {}
    }

    /**
     * Deletes originals whose sealed copies were checked.
     *
     * @param done gets whether all of them are gone
     */
    void deleteOriginals(List<String> sources, Consumer<Boolean> done) {
        ContentResolver resolver = app.getContentResolver();
        work(
                () -> {
                    boolean all = true;
                    for (String source : sources)
                        try {
                            all &= DocumentsContract.deleteDocument(resolver, Uri.parse(source));
                        } catch (FileNotFoundException | RuntimeException refused) {
                            all = false;
                        }
                    return all;
                },
                done);
    }

    /** Ends hiding; the video returns to the library. */
    void show(PrivateVideos.Entry entry, Consumer<Boolean> done) {
        drop(
                entry,
                dropped -> {
                    if (dropped) app.library.add(entry.source(), entry.title());
                    done.accept(dropped);
                });
    }

    /** Removes an entry and its sealed copy for good. */
    void drop(PrivateVideos.Entry entry, Consumer<Boolean> done) {
        work(
                () -> {
                    try {
                        videos.remove(entry.id());
                    } catch (IllegalStateException unprotected) {
                        return false;
                    }
                    return !entry.sealed() || file(entry.id()).delete();
                },
                done);
    }

    /** Writes a decrypted copy where the gallery finds it. */
    void export(PrivateVideos.Entry entry, IntConsumer percent, Consumer<Boolean> done) {
        IntConsumer progress = share -> main.post(() -> percent.accept(share * 2));
        work(
                () -> {
                    try (SealedFile sealed = open(entry.id())) {
                        GalleryFiles.save(
                                app,
                                name(entry.title()),
                                mime(entry.title()),
                                file -> {
                                    try (OutputStream out =
                                            new FileOutputStream(file.getFileDescriptor())) {
                                        sealed.copy(out, steps(sealed.length(), 0, progress));
                                    }
                                });
                        return true;
                    } catch (IOException | RuntimeException failed) {
                        return false;
                    }
                },
                done);
    }

    private static String name(String title) {
        String name = title.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|]+", " ").trim();
        return name.isEmpty() ? "Kadr" : name;
    }

    private static String mime(String title) {
        String extension = title.substring(title.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        return type != null && type.startsWith("video/") ? type : "video/x-matroska";
    }
}
