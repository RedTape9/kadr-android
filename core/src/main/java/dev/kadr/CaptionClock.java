package dev.kadr;

/**
 * The time between two reports of the engine, which only come a few times per second. Never goes
 * back a little, so that subtitles do not flicker.
 */
public final class CaptionClock {
    private static final long GAP = 1500, JITTER = 400;
    private long reported = -1, base, since, shown;

    /**
     * @param position as the engine reports it
     * @param now of any steady clock, in milliseconds
     */
    public long time(long position, boolean playing, float speed, long now) {
        if (position != reported || !playing) {
            reported = position;
            base = position;
            since = now;
        }
        long time = base + (playing ? Math.min(GAP, Math.round((now - since) * (double) speed)) : 0);
        if (playing && time < shown && shown - time < JITTER) return shown;
        return shown = time;
    }
}
