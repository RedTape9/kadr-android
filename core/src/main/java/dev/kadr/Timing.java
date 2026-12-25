package dev.kadr;

import java.util.*;

/**
 * Brings subtitles in line with the video.
 *
 * @param delay in milliseconds; positive shows them later
 * @param rate made for this frame rate, but played with another
 */
public record Timing(long delay, Rate rate) {
    /** Common mix-ups of films, television and discs. */
    public enum Rate {
        SAME(1, 1),
        FILM_TO_PAL(24000 / 1001.0, 25),
        PAL_TO_FILM(25, 24000 / 1001.0),
        CINEMA_TO_PAL(24, 25),
        PAL_TO_CINEMA(25, 24),
        FILM_TO_CINEMA(24000 / 1001.0, 24),
        CINEMA_TO_FILM(24, 24000 / 1001.0),
        NTSC_TO_FILM(30000 / 1001.0, 24000 / 1001.0),
        NTSC_TO_PAL(30000 / 1001.0, 25);

        /** Frames per second the subtitles were made for, and those of the video. */
        public final double from, to;

        Rate(double from, double to) {
            this.from = from;
            this.to = to;
        }
    }

    public static final Timing NONE = new Timing(0, Rate.SAME);
    public static final int LONGEST = 600_000;

    public Timing {
        delay = Math.max(-LONGEST, Math.min(LONGEST, delay));
    }

    public Timing withDelay(long millis) {
        return new Timing(millis, rate);
    }

    public Timing withRate(Rate value) {
        return new Timing(delay, value);
    }

    /** The time inside the subtitles for a time of the video. */
    public long inside(long time) {
        return Math.round((time - delay) * (rate.to / rate.from));
    }

    public static List<Rate> rates() {
        return Arrays.asList(Rate.values());
    }
}
