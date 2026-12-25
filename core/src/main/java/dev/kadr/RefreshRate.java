package dev.kadr;

import java.util.List;

/** Finds the refresh rate at which every picture of a video is shown equally long. */
public final class RefreshRate {
    /** One more or less in 500 pictures is not seen, such as 23.976 at 24 hertz. */
    private static final double CLOSE = .002;

    private static final float SLOWEST = 10, FASTEST = 250;

    /** One way a display can work; sizes in pixels, the rate in hertz. */
    public record Mode(int id, int width, int height, float rate) {}

    private RefreshRate() {}

    /**
     * @return the current mode if it suits already or none does better
     */
    public static Mode best(float frames, Mode current, List<Mode> all) {
        if (!known(frames) || deviation(frames, current.rate()) <= CLOSE) return current;
        Mode best = current;
        double least = CLOSE;
        for (Mode mode : all) {
            // Another resolution would do more harm than good.
            if (mode.width() != current.width() || mode.height() != current.height()) continue;
            double deviation = deviation(frames, mode.rate());
            boolean faster = best != current && mode.rate() > best.rate();
            if (deviation < least - 1e-5 || deviation <= least + 1e-5 && (best == current || faster)) {
                best = mode;
                least = deviation;
            }
        }
        return best;
    }

    public static boolean known(float frames) {
        return frames >= SLOWEST && frames <= FASTEST;
    }

    /** How far the rate is from the next multiple of the pictures per second. */
    private static double deviation(float frames, float rate) {
        double times = Math.max(1, Math.round(rate / frames));
        return Math.abs(rate / (frames * times) - 1);
    }
}
