package dev.kadr;

/** Seeking with a swipe. The higher the finger moves away, the finer it gets. */
public final class Scrub {
    private static final long FULL_WIDTH = 120_000;
    private double time;
    private float precision = 1;

    public void begin(long time) {
        this.time = time;
        precision = 1;
    }

    /**
     * @param across way since the last call as a share of the width
     * @param up how far the finger is above its starting point as a share of the height
     * @param sensitivity in percent
     * @return the time to show
     */
    public long move(float across, float up, int sensitivity, long duration) {
        precision = up < .2f ? 1 : up < .4f ? .5f : up < .6f ? .25f : .1f;
        time += (double) across * FULL_WIDTH * precision * sensitivity / 100;
        time = Math.max(0, duration > 0 ? Math.min(duration, time) : time);
        return Math.round(time);
    }

    /** 1 is the normal speed, smaller is finer. */
    public float precision() {
        return precision;
    }
}
