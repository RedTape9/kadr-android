package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.*;
import java.util.Locale;

/**
 * Copies one file and goes on where it stopped, after a lost connection as well as after days. A
 * file that has changed on the server meanwhile is started again.
 */
public final class Transfer {
    /** Where the copy grows. */
    public interface Target {
        /** Bytes that are already there. */
        long size() throws IOException;

        /** Bytes that still fit. */
        long free() throws IOException;

        /** Drops everything behind the position and goes on there. */
        OutputStream append(long position) throws IOException;
    }

    public interface Listener {
        /**
         * Called on the working thread and often.
         *
         * @param size -1 if unknown
         * @param version to pass to the next transfer of this file
         */
        void progress(long done, long size, String version);
    }

    public interface Pause {
        void sleep(long millis) throws InterruptedException;
    }

    /** Stays free, because a full device behaves badly. */
    static final long RESERVE = 50 << 20;

    private static final int ATTEMPTS = 5;
    private static final long FIRST_PAUSE = 1000;
    private static final int BLOCK = 1 << 16;
    private static final long CHECK = 16 << 20;
    private final Content content;
    private final Target target;
    private final Listener listener;
    private final Pause pause;
    private String version;
    private long done;

    /**
     * @param version of the file when the earlier part was copied, or empty
     */
    public Transfer(Content content, Target target, String version, Listener listener) {
        this(content, target, version, listener, Thread::sleep);
    }

    Transfer(Content content, Target target, String version, Listener listener, Pause pause) {
        this.content = content;
        this.target = target;
        this.version = version;
        this.listener = listener;
        this.pause = pause;
    }

    /** Blocks until the copy is complete. What was copied stays there if it fails. */
    public void run(Task task) throws SourceException {
        int failures = 0;
        done = size();
        while (true) {
            long before = done;
            try {
                step(task);
                return;
            } catch (SourceException failure) {
                if (!failure.temporary()) throw failure;
                failures = done > before ? 1 : failures + 1;
                if (failures >= ATTEMPTS) throw failure;
            }
            try {
                pause.sleep(FIRST_PAUSE << failures - 1);
                task.check();
            } catch (InterruptedException | IOException stopped) {
                throw new SourceException(Reason.CANCELLED);
            }
        }
    }

    private long size() throws SourceException {
        try {
            return target.size();
        } catch (IOException failure) {
            throw new SourceException(Reason.STORAGE);
        }
    }

    private void step(Task task) throws SourceException {
        Content.Part part = content.open(done, task);
        try {
            if (done > 0 && !same(part)) {
                part.close();
                done = 0;
                part = content.open(0, task);
            }
            version = part.version();
            // An empty rest needs no space and no copying.
            if (part.size() >= 0) room(part.size() - done);
            part.skipTo(done);
            copy(part, task);
            if (part.size() >= 0 && done < part.size()) throw new SourceException(Reason.UNREACHABLE);
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        } finally {
            part.close();
        }
    }

    /** Without a version, at least the copy must not be longer than the file. */
    private boolean same(Content.Part part) {
        boolean fits = part.size() < 0 || done <= part.size();
        // Refusing a range behind the end, some servers do not name the version.
        boolean complete = part.version().isEmpty() && done == part.size();
        return fits && (complete || part.version().equals(version));
    }

    private void room(long needed) throws SourceException {
        long free;
        try {
            free = target.free();
        } catch (IOException failure) {
            throw new SourceException(Reason.STORAGE);
        }
        if (needed > 0 && free - needed < RESERVE) throw new SourceException(Reason.NO_SPACE);
    }

    private void copy(Content.Part part, Task task) throws IOException {
        InputStream in = part.in();
        if (done == 0) in = checked(part);
        byte[] buffer = new byte[BLOCK];
        long check = CHECK;
        try (OutputStream out = append()) {
            listener.progress(done, part.size(), version);
            for (int read; (read = in.read(buffer)) >= 0; ) {
                write(out, buffer, read);
                done += read;
                listener.progress(done, part.size(), version);
                // Others use the storage as well.
                if ((check -= read) <= 0) {
                    room(1);
                    check = CHECK;
                }
                task.check();
            }
        }
    }

    private OutputStream append() throws SourceException {
        try {
            return target.append(done);
        } catch (IOException | RuntimeException failure) {
            throw new SourceException(Reason.STORAGE);
        }
    }

    private void write(OutputStream out, byte[] buffer, int length) throws SourceException {
        try {
            out.write(buffer, 0, length);
        } catch (IOException failure) {
            room(1);
            throw new SourceException(Reason.STORAGE);
        }
    }

    /** Looks at the beginning before anything is stored. */
    private static InputStream checked(Content.Part part) throws IOException {
        byte[] start = new byte[BLOCK];
        int length = 0;
        for (int read; length < BLOCK && (read = part.in().read(start, length, BLOCK - length)) >= 0; )
            length += read;
        if (unsuitable(part.type(), new String(start, 0, length, ISO_8859_1)))
            throw new SourceException(Reason.PROTECTED);
        return new SequenceInputStream(new ByteArrayInputStream(start, 0, length), part.in());
    }

    /**
     * Whether it is a list of pieces, an error page or marked as encrypted. Kadr does not try to
     * get around protection.
     */
    static boolean unsuitable(String type, String start) {
        String kind = type.toLowerCase(Locale.ROOT);
        if (kind.contains("mpegurl") || kind.contains("dash+xml") || kind.contains("dtcp")) return true;
        String text = start.trim();
        if (text.startsWith("#EXTM3U") || text.regionMatches(true, 0, "<!doctype html", 0, 14)) return true;
        if (text.startsWith("<") && text.contains("<MPD")) return true;
        // Boxes of MP4 files with common encryption.
        boolean mp4 = start.startsWith("ftyp", 4);
        return mp4 && (start.contains("pssh") || start.contains("encv") || start.contains("sinf"));
    }
}
