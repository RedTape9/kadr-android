package dev.kadr;

/** Decides when a lost stream is opened again. The caller supplies the time in milliseconds. */
public final class Reconnect {
    public static final int ATTEMPTS = 5;
    public static final long FIRST_DELAY = 1000, MAX_DELAY = 30_000;

    /** A connection that lasts this long counts as restored. */
    public static final long STABLE = 10_000;

    private static final long NEVER = -1;
    private int attempts;
    private final long firstDelay;
    private int attempt;
    private long due = NEVER, connected = NEVER;

    public Reconnect() {
        this(ATTEMPTS, FIRST_DELAY);
    }

    public Reconnect(int attempts, long firstDelay) {
        this.attempts = attempts;
        this.firstDelay = firstDelay;
    }

    void limit(int count) {
        attempts = count;
    }

    /** Schedules the next attempt; false if there is none left. */
    public boolean lost(long now) {
        if (connected != NEVER && now - connected >= STABLE) attempt = 0;
        connected = due = NEVER;
        if (attempt >= attempts) return false;
        due = now + Math.min(MAX_DELAY, firstDelay << Math.min(attempt, 20));
        attempt++;
        return true;
    }

    /** True once when it is time to connect. */
    public boolean due(long now) {
        if (due == NEVER || now < due) return false;
        due = NEVER;
        return true;
    }

    public void connected(long now) {
        if (connected == NEVER) connected = now;
    }

    /** Tries again without delay, for example on a new network. */
    public void now(long now) {
        attempt = 1;
        connected = NEVER;
        due = now;
    }

    public void reset() {
        attempt = 0;
        connected = due = NEVER;
    }

    public boolean waiting() {
        return due != NEVER;
    }

    public long remaining(long now) {
        return waiting() ? Math.max(0, due - now) : 0;
    }

    /** The current or last attempt, starting at 1; 0 if the connection was never lost. */
    public int attempt() {
        return attempt;
    }

    /** At least the current attempt, in case the limit was lowered meanwhile. */
    public int attempts() {
        return Math.max(attempts, attempt);
    }
}
