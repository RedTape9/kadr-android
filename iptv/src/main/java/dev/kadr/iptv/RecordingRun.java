package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.io.OutputStream;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Records a broadcast until a given time. When the connection is lost, it starts another one and
 * continues in the next part, however often that takes.
 */
public final class RecordingRun {
    public interface Origin {
        /** Finds out how to reach the stream now. Addresses may only be valid once. */
        StreamCopy.Access open(int attempt, Task task) throws IptvException;
    }

    /** Where the parts are kept. */
    public interface Shelf {
        /** Creates the next part. */
        OutputStream create(String extension) throws IOException;

        /** Removes the part created last. */
        void discard();

        /** Bytes that can still be stored, or -1 if unknown. */
        long free() throws IOException;
    }

    public interface Listener {
        /**
         * Called on the working thread, at most about once per second.
         *
         * @param running whether data is arriving
         * @param bytes of all parts of this run
         */
        void changed(boolean running, long bytes);
    }

    /** What is left on the device when recording stops. */
    public static final long RESERVE = 200L << 20;

    private static final long CHECKED = 4L << 20;
    private static final int[] PAUSES = {1, 1, 2, 4, 8, 15, 30};
    private static final Set<Reason> FINAL =
            EnumSet.of(
                    Reason.PROTECTED,
                    Reason.SEPARATE_SOUND,
                    Reason.STORAGE,
                    Reason.INVALID_ADDRESS,
                    Reason.CANCELLED);
    private final Origin origin;
    private final Shelf shelf;
    private final Listener listener;
    private final LongSupplier clock;
    private final LongSupplier until;
    private final StreamCopy copy = new StreamCopy();
    private volatile boolean moving;
    private long total;
    private long told;

    /**
     * @param clock in milliseconds since 1970
     * @param until when to stop, which may change meanwhile
     */
    public RecordingRun(
            Origin origin,
            Shelf shelf,
            Listener listener,
            LongSupplier clock,
            LongSupplier until) {
        this.origin = origin;
        this.shelf = shelf;
        this.listener = listener;
        this.clock = clock;
        this.until = until;
    }

    /** Gives up the connection and asks the origin for another one. */
    public void reconnect() {
        moving = true;
    }

    private boolean over() {
        return clock.getAsLong() >= until.getAsLong();
    }

    /**
     * Blocks until the time is over, the task is cancelled or going on makes no sense.
     *
     * @return why it stopped early, or null
     */
    public Reason run(Task task) {
        Reason last = null;
        int failures = 0;
        for (int attempt = 0; !over(); attempt++) {
            long before = total;
            moving = false;
            try (Part part = new Part()) {
                try {
                    if (copy.run(origin.open(attempt, task), part, task)) return null;
                } catch (IptvException failure) {
                    if (over()) break;
                    last = failure.reason();
                    if (last == Reason.PROTECTED) part.discard();
                    if (FINAL.contains(last)) return last;
                }
            }
            listener.changed(false, total);
            failures = total > before ? 0 : failures + 1;
            if (!pause(PAUSES[Math.min(failures, PAUSES.length - 1)], task))
                return Reason.CANCELLED;
        }
        return total > 0 ? null : last == null ? Reason.EMPTY : last;
    }

    private boolean pause(int seconds, Task task) {
        for (int i = 0; i < seconds * 10 && !over(); i++) {
            if (task.cancelled()) return false;
            try {
                Thread.sleep(100);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return !task.cancelled();
    }

    private final class Part implements StreamCopy.Target, AutoCloseable {
        private OutputStream out;
        private long unchecked = CHECKED;

        public void begin(String extension) throws IOException {
            close();
            check();
            out = shelf.create(extension);
        }

        private void check() throws IOException {
            long free = shelf.free();
            if (free >= 0 && free < RESERVE) throw new IptvException(Reason.STORAGE);
            unchecked = 0;
        }

        public void write(byte[] data, int from, int count) throws IOException {
            if (over()) throw new IptvException(Reason.CANCELLED);
            if (moving) throw new IptvException(Reason.UNREACHABLE);
            out.write(data, from, count);
            total += count;
            unchecked += count;
            if (unchecked >= CHECKED) check();
            long now = System.nanoTime();
            if (told == 0 || now - told > 1_000_000_000L) {
                told = now;
                listener.changed(true, total);
            }
        }

        void discard() {
            if (out == null) return;
            close();
            shelf.discard();
        }

        public void close() {
            if (out == null) return;
            try {
                out.close();
            } catch (IOException ignored) {
                // What has been written before is still of use.
            }
            out = null;
        }
    }
}
