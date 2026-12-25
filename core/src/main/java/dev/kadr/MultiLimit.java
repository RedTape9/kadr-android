package dev.kadr;

/** How many pictures a device can play at the same time. */
public final class MultiLimit {
    public static final int MOST = 9;
    private static final long GIGABYTE = 1L << 30;

    private MultiLimit() {}

    /**
     * The number of decoders alone says little: most devices claim to have many, but share one
     * chip and little memory among them.
     *
     * @param decoders that may run in hardware at the same time, or 0 if unknown
     * @param cores of the processor
     * @param memory of the device in bytes
     * @param weak whether Android itself saves memory
     */
    public static int of(int decoders, int cores, long memory, boolean weak) {
        int most = 2;
        // Devices sold with 3, 4, 6 or 8 GB report a little less.
        if (!weak && cores >= 4 && memory >= 2.5 * GIGABYTE) most = 4;
        if (!weak && cores >= 8 && memory >= 5.5 * GIGABYTE) most = 6;
        if (!weak && cores >= 8 && memory >= 7 * GIGABYTE) most = MOST;
        return decoders == 0 ? Math.min(most, 4) : Math.max(1, Math.min(most, decoders));
    }

    /**
     * @param shown pictures since the last check
     * @param lost ones that came too late meanwhile
     */
    public static boolean overloaded(int shown, int lost) {
        return shown + lost > 50 && lost * 5 > shown + lost;
    }
}
