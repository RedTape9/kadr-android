package dev.kadr.iptv;

/** Progress and cancellation of a long operation. Can be used from any thread. */
public final class Task {
    public interface Listener {
        /**
         * Called on the working thread, at most a few times per second.
         *
         * @param bytes read so far of the current download
         * @param total expected bytes, or -1 if unknown
         */
        void progress(long bytes, long total);
    }

    private static final long INTERVAL = 200_000_000L;
    private final Listener listener;
    private volatile boolean cancelled;
    private Runnable abort;
    private long reported;

    public Task() {
        this((bytes, total) -> {});
    }

    public Task(Listener listener) {
        this.listener = listener;
        reported = System.nanoTime() - INTERVAL;
    }

    public void cancel() {
        Runnable action;
        synchronized (this) {
            cancelled = true;
            action = abort;
            abort = null;
        }
        // Closing a connection is network access, which Android forbids on the main thread.
        if (action != null) new Thread(action, "iptv-cancel").start();
    }

    public boolean cancelled() {
        return cancelled;
    }

    public void check() throws IptvException {
        if (cancelled) throw new IptvException(IptvException.Reason.CANCELLED);
    }

    /** Runs the action on cancellation, unless another one replaces it before. */
    public void onCancel(Runnable action) throws IptvException {
        synchronized (this) {
            if (!cancelled) abort = action;
        }
        check();
    }

    void progress(long bytes, long total) {
        long now = System.nanoTime();
        if (bytes != total && now - reported < INTERVAL) return;
        reported = now;
        listener.progress(bytes, total);
    }
}
