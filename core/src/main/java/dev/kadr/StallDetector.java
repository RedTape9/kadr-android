package dev.kadr;

/** Notices a stream that claims to play although nothing arrives any more. */
final class StallDetector {
    static final long LIMIT = 20_000;
    private long position = -1, since;
    private boolean moved;

    void reset() {
        position = -1;
        moved = false;
    }

    /** Streams that never report a position are not judged. */
    boolean stalled(long position, boolean playing, long now) {
        if (position != this.position || !playing) {
            moved |= this.position >= 0 && position > this.position;
            this.position = position;
            since = now;
        }
        return moved && now - since >= LIMIT;
    }
}
