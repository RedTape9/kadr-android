package dev.kadr;

/**
 * Changes to the sound that apply while playing.
 *
 * @param night raises quiet dialogue and tames loud effects
 * @param balance from -100, only left, to 100, only right
 */
public record Sound(boolean night, int balance) {
    public static final Sound PLAIN = new Sound(false, 0);
    /** In decibels. */
    static final float SILENT = -80;

    public Sound {
        balance = Math.max(-100, Math.min(100, balance));
    }

    public boolean plain() {
        return equals(PLAIN);
    }

    /** Gain of the left channel in decibels. */
    public float left() {
        return gain(balance);
    }

    /** Gain of the right channel in decibels. */
    public float right() {
        return gain(-balance);
    }

    private static float gain(int away) {
        if (away <= 0) return 0;
        return away == 100 ? SILENT : (float) (20 * Math.log10(1 - away / 100.0));
    }
}
