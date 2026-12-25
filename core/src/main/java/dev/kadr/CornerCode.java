package dev.kadr;

/** Opens after touching all four corners clockwise, beginning at the top left. */
public final class CornerCode {
    private static final long LIMIT = 5000;
    private static final float SIZE = .22f;
    private int done;
    private long started;

    /** Returns whether this touch completes the code. */
    public boolean touch(float x, float y, int width, int height, long now) {
        int corner = corner(x / width, y / height);
        if (corner != done || done > 0 && now - started > LIMIT) done = 0;
        if (corner != done) return false;
        if (done == 0) started = now;
        done = (done + 1) % 4;
        return done == 0;
    }

    /** 0 to 3 clockwise from the top left, or -1. */
    private static int corner(float x, float y) {
        boolean left = x < SIZE, right = x > 1 - SIZE, top = y < SIZE, bottom = y > 1 - SIZE;
        if (top) return left ? 0 : right ? 1 : -1;
        if (bottom) return right ? 2 : left ? 3 : -1;
        return -1;
    }
}
