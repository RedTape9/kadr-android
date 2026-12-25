package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.util.EnumSet;
import java.util.Set;

/**
 * Fills a ring with a broadcast over a single connection, whoever reads from it. Once something has
 * arrived, a lost connection is set up again.
 */
public final class LiveFeed {
    /** How long to try when a server that has worked before is gone. */
    private static final long PATIENCE = 60_000;

    private static final long LONGEST_PAUSE = 8000;
    private static final Set<Reason> FINAL =
            EnumSet.of(
                    Reason.PROTECTED,
                    Reason.SEPARATE_SOUND,
                    Reason.STORAGE,
                    Reason.WRONG_FORMAT,
                    Reason.INVALID_ADDRESS,
                    Reason.CANCELLED);
    private final RecordingRun.Origin origin;
    private final StreamRing ring;
    private final long patience;

    /**
     * @param grace milliseconds in which even the first connection may fail, for example until
     *     another one has ended
     */
    public LiveFeed(RecordingRun.Origin origin, StreamRing ring, long grace) {
        this.origin = origin;
        this.ring = ring;
        patience = grace;
    }

    /**
     * Blocks until the broadcast ends or cannot be received any more.
     *
     * @return the reason, or null if it is over
     */
    public Reason run(Task task) {
        StreamCopy copy = new StreamCopy();
        long since = System.nanoTime();
        long pause = 500;
        long[] size = {0};
        StreamCopy.Target counted =
                new StreamCopy.Target() {
                    public void begin(String extension) throws java.io.IOException {
                        ring.begin(extension);
                    }

                    public void write(byte[] data, int from, int count)
                            throws java.io.IOException {
                        ring.write(data, from, count);
                        size[0] += count;
                    }
                };
        try {
            for (int attempt = 0; ; attempt++) {
                long before = size[0];
                Reason failure = Reason.UNREACHABLE;
                try {
                    if (copy.run(origin.open(attempt, task), counted, task)) return null;
                } catch (IptvException known) {
                    failure = known.reason();
                }
                if (FINAL.contains(failure)) return failure;
                if (size[0] > before) {
                    since = System.nanoTime();
                    pause = 500;
                }
                long waited = (System.nanoTime() - since) / 1_000_000;
                if (waited > (size[0] == 0 ? patience : PATIENCE)) return failure;
                if (!sleep(pause, task)) return Reason.CANCELLED;
                pause = Math.min(LONGEST_PAUSE, 2 * pause);
            }
        } finally {
            ring.finish();
        }
    }

    private static boolean sleep(long milliseconds, Task task) {
        for (long left = milliseconds; left > 0 && !task.cancelled(); left -= 100)
            try {
                Thread.sleep(100);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return false;
            }
        return !task.cancelled();
    }
}
