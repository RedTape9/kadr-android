package dev.kadr;

/**
 * Changes to picture and sound that need the media to be loaded again.
 *
 * @param gamma in percent; anything but 100 needs software decoding
 * @param passthrough hands AC-3, E-AC-3 and DTS to a receiver that understands them
 */
public record Processing(int gamma, boolean mono, boolean passthrough) {
    public static final int NEUTRAL = 100, MIN_GAMMA = 20, MAX_GAMMA = 300;
    public static final Processing NONE = new Processing(NEUTRAL, false, false);

    public Processing {
        gamma = Math.max(MIN_GAMMA, Math.min(MAX_GAMMA, gamma));
    }

    /** Hardware frames never pass through the picture filter. */
    public boolean needsSoftware() {
        return gamma != NEUTRAL;
    }
}
