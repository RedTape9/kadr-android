package dev.kadr;

/**
 * One scale for the volume of the system and the amplification above it.
 *
 * @param step of the system's volume
 * @param percent of the original level
 */
public record Loudness(int step, int percent) {
    /**
     * @param level 1 is the loudest without amplification, 2 the loudest with it
     */
    public static Loudness of(float level, int steps, boolean boost) {
        float allowed = Math.max(0, Math.min(boost ? 2 : 1, level));
        return new Loudness(
                Math.round(Math.min(1, allowed) * steps),
                100 + Math.round(Math.max(0, allowed - 1) * (MediaEngine.MAX_VOLUME - 100)));
    }

    public float level(int steps) {
        if (step < steps) return (float) step / steps;
        return 1 + (percent - 100) / (MediaEngine.MAX_VOLUME - 100f);
    }
}
