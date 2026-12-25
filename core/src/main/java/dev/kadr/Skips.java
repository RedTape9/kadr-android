package dev.kadr;

/** Adds up jumps that quickly follow each other in the same direction. */
public final class Skips {
    static final long WINDOW = 1000;
    private int total;
    private long target, last;

    public boolean continues(int direction, long now) {
        return total != 0 && total > 0 == direction > 0 && now - last <= WINDOW;
    }

    /**
     * @param position where the engine is; it may lag behind the previous jump
     * @return where to go
     */
    public long jump(int direction, int seconds, long position, long duration, long now) {
        if (!continues(direction, now)) {
            total = 0;
            target = position;
        }
        total += direction * seconds;
        target = Playback.clamp(target + direction * seconds * 1000L, duration);
        last = now;
        return target;
    }

    /** Seconds since the first jump, negative when going back. */
    public int total() {
        return total;
    }

    public void reset() {
        total = 0;
    }
}
