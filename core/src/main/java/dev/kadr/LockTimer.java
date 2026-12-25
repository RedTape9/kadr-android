package dev.kadr;

/** Decides when the app has been away for so long that it has to be unlocked again. */
public final class LockTimer {
    private boolean locked = true;
    private long left = -1;

    public boolean locked() {
        return locked;
    }

    public void unlock() {
        locked = false;
        left = -1;
    }

    /** No screen of the app is visible any more. */
    public void hidden(long now) {
        if (!locked) left = now;
    }

    /**
     * A screen of the app appears.
     *
     * @param pause how long the app may be away in milliseconds
     */
    public void shown(long now, long pause) {
        if (left >= 0 && now - left >= pause) locked = true;
        left = -1;
    }
}
