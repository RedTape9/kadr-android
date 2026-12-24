package dev.kadr.iptv;

/**
 * Where times and channels are in a guide, in pixels from its start.
 *
 * @param from the moment at place 0
 */
public record TimeScale(long from, float hourWidth, int rowHeight) {
    private static final float HOUR = 3_600_000;

    public float x(long time) {
        return (time - from) / HOUR * hourWidth;
    }

    public long time(float x) {
        return from + (long) (x / hourWidth * HOUR);
    }

    public int row(float y) {
        return Math.max(0, (int) (y / rowHeight));
    }

    public int y(int row) {
        return row * rowHeight;
    }
}
