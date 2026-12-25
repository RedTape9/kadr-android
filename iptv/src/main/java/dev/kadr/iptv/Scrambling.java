package dev.kadr.iptv;

/**
 * Notices a transport stream that is encrypted for the card of a receiver. Looks at the headers of
 * the first packets only.
 */
final class Scrambling {
    private static final int PACKET = 188, ENOUGH = 2000;
    private final byte[] header = new byte[4];
    private long place;
    private int packets, scrambled;
    private boolean lost;

    /**
     * @return whether most packets seen so far are encrypted, once there are enough of them
     */
    boolean found(byte[] data, int from, int count) {
        if (lost || packets >= ENOUGH) return false;
        for (int i = from; i < from + count; i++, place++) {
            int inside = (int) (place % PACKET);
            if (inside >= 4) continue;
            header[inside] = data[i];
            if (inside == 0 && data[i] != 0x47) lost = true;
            if (inside == 3 && packet()) return true;
            if (lost) return false;
        }
        return false;
    }

    private boolean packet() {
        boolean content = (header[3] & 0x10) != 0;
        if (!content || packets >= ENOUGH) return false;
        if ((header[3] & 0xc0) != 0) scrambled++;
        return ++packets == ENOUGH && scrambled > ENOUGH / 2;
    }
}
