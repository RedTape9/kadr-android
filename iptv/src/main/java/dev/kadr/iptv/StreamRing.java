package dev.kadr.iptv;

import java.io.*;
import java.util.*;

/**
 * Keeps the last part of a broadcast in files, so that it can be paused and rewound. One thread
 * writes; any number of readers follow, and wait at the end for what comes next. What is too old
 * or too much is deleted. Times are milliseconds since the ring was created.
 */
public final class StreamRing implements StreamCopy.Target, Closeable {
    private static final long PIECE = 4L << 20;
    private static final long STEP = 400;
    private final File folder;
    private final long longest;
    private final long most;
    private final StreamClock clock = new StreamClock();
    private final long created = System.nanoTime();
    private final ArrayDeque<Piece> pieces = new ArrayDeque<>();
    private final ArrayDeque<Place> places = new ArrayDeque<>();
    private long written;
    private boolean finished, closed;

    /** A moment and where it is in the stream. Always the start of a packet. */
    public record Place(long time, long offset) {}

    private static final class Piece {
        final File file;
        final long start;
        final RandomAccessFile out;
        long size;

        Piece(File file, long start) throws IOException {
            this.file = file;
            this.start = start;
            out = new RandomAccessFile(file, "rw");
        }
    }

    /**
     * @param folder only for this ring; whatever is in it is deleted
     * @param longest milliseconds to keep
     * @param most bytes to keep
     */
    public StreamRing(File folder, long longest, long most) throws IOException {
        this.folder = folder;
        this.longest = longest;
        this.most = Math.max(2 * PIECE, most);
        clean(folder);
        if (!folder.mkdirs() && !folder.isDirectory()) throw new IOException();
    }

    /** Deletes a folder with everything in it, for example after a crash. */
    public static void clean(File folder) {
        File[] files = folder.listFiles();
        if (files != null) for (File file : files) clean(file);
        folder.delete();
    }

    /** Only transport streams can be joined at any point. */
    public synchronized void begin(String extension) throws IOException {
        if (!extension.equals("ts")) throw new IptvException(IptvException.Reason.WRONG_FORMAT);
        // The rest of a packet that was cut off would shift all that follow.
        int rest = clock.rest();
        if (rest > 0) write(new byte[rest], 0, rest);
        clock.restart();
    }

    public synchronized void write(byte[] data, int from, int count) throws IOException {
        if (closed) throw new IptvException(IptvException.Reason.CANCELLED);
        Piece piece = pieces.peekLast();
        if (piece == null || piece.size >= PIECE) {
            piece = new Piece(new File(folder, written + ".ts"), written);
            pieces.add(piece);
        }
        // Where a packet starts, that is where a reader may join.
        long packet = written + clock.rest();
        piece.out.write(data, from, count);
        piece.size += count;
        written += count;
        clock.read(data, from, count);
        long now = time();
        boolean step = places.isEmpty() || now - places.peekLast().time() >= STEP;
        if (step && packet < written) places.add(new Place(now, packet));
        trim(now);
        notifyAll();
    }

    private long time() {
        // Some radio channels send no clock.
        return clock.known() ? clock.time() : (System.nanoTime() - created) / 1_000_000;
    }

    private void trim(long now) {
        while (pieces.size() > 1) {
            Piece oldest = pieces.peekFirst();
            long end = oldest.start + oldest.size;
            boolean large = written - oldest.start > most;
            boolean old = placeBefore(end) != null && placeBefore(end).time() < now - longest;
            if (!large && !old) return;
            pieces.removeFirst();
            remove(oldest);
            while (!places.isEmpty() && places.peekFirst().offset() < end) places.removeFirst();
        }
    }

    /** The last known moment of what comes before an offset, or null. */
    private Place placeBefore(long offset) {
        Place result = null;
        for (Place each : places) {
            if (each.offset() >= offset) break;
            result = each;
        }
        return result;
    }

    private static void remove(Piece piece) {
        try {
            piece.out.close();
        } catch (IOException ignored) {
            // It is deleted anyway.
        }
        piece.file.delete();
    }

    /** The oldest moment that is still there. */
    public synchronized long start() {
        return places.isEmpty() ? 0 : places.peekFirst().time();
    }

    /** The latest moment. */
    public synchronized long end() {
        return places.isEmpty() ? 0 : Math.max(places.peekLast().time(), time());
    }

    public synchronized boolean empty() {
        return written == 0;
    }

    /** Where to start reading to see a moment, as close as possible. */
    public synchronized Place at(long time) {
        Place result = null;
        for (Place each : places) {
            if (result != null && each.time() > time) break;
            result = each;
        }
        return result == null ? new Place(0, 0) : result;
    }

    /** Nothing more will come; readers end when they have got everything. */
    public synchronized void finish() {
        finished = true;
        notifyAll();
    }

    public InputStream read(Place from) {
        return new Reader(from.offset());
    }

    @Override
    public synchronized void close() {
        closed = finished = true;
        for (Piece each : pieces) remove(each);
        pieces.clear();
        places.clear();
        clean(folder);
        notifyAll();
    }

    private final class Reader extends InputStream {
        private long offset;
        private Piece piece;
        private RandomAccessFile file;

        Reader(long offset) {
            this.offset = offset;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        public int read(byte[] to, int from, int size) throws IOException {
            if (size == 0) return 0;
            int count;
            synchronized (StreamRing.this) {
                while (offset >= written && !finished) await();
                if (closed || offset >= written) return -1;
                if (piece == null) open();
                long left = piece.start + piece.size - offset;
                // The piece is full and the next one has begun.
                if (left <= 0) {
                    open();
                    left = piece.start + piece.size - offset;
                }
                count = (int) Math.min(size, left);
            }
            file.seek(offset - piece.start);
            int read = file.read(to, from, count);
            if (read > 0) offset += read;
            return read;
        }

        private void await() throws IOException {
            try {
                StreamRing.this.wait();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException();
            }
        }

        private void open() throws IOException {
            close();
            // Too slow or paused for too long: goes on with the oldest that is left.
            if (offset < pieces.peekFirst().start)
                offset = places.isEmpty() ? pieces.peekFirst().start : places.peekFirst().offset();
            for (Piece each : pieces)
                if (offset >= each.start && offset < each.start + each.size) piece = each;
            if (piece == null) throw new EOFException();
            // An open file can be read even after it was deleted.
            file = new RandomAccessFile(piece.file, "r");
        }

        public void close() throws IOException {
            if (file != null) file.close();
            file = null;
            piece = null;
        }
    }
}
