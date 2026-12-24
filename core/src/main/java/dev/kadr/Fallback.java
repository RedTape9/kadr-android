package dev.kadr;

/** Goes through the variants of a channel when one fails. Times are in milliseconds. */
public final class Fallback {
    /** A variant that ran this long was fine, so later all others may be tried again. */
    public static final long STABLE = 30_000;

    private final int count;
    private int current;
    private int tried = 1;
    private long since = -1;

    public Fallback(int count) {
        this.count = count;
    }

    public int current() {
        return current;
    }

    public void playing(long now) {
        if (since < 0) since = now;
    }

    /**
     * The current variant has failed.
     *
     * @return whether another one is worth a try; it is the current one then
     */
    public boolean next(long now) {
        if (since >= 0 && now - since >= STABLE) tried = 1;
        since = -1;
        if (tried >= count) return false;
        tried++;
        current = (current + 1) % count;
        return true;
    }

    /** The user prefers another variant. */
    public void choose(int variant) {
        current = variant;
        tried = 1;
        since = -1;
    }
}
