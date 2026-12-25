package dev.kadr.iptv;

/**
 * Reads from a transport stream how much time it covers. Its own clock is used instead of the time
 * of arrival, because servers send the last seconds at once when somebody joins.
 */
final class StreamClock {
    private static final int PACKET = 188;

    /** Clocks that jump further belong to another programme or connection. */
    private static final long JUMP = 5000;

    private final byte[] packet = new byte[12];
    private int inside;
    private int source = -1;
    private long last = -1;
    private long time;

    /** Milliseconds from the first packet to the last one with a clock. */
    long time() {
        return time;
    }

    /** Whether the stream has told a time at all. */
    boolean known() {
        return last >= 0;
    }

    /** A new connection starts with a new packet. */
    void restart() {
        inside = 0;
    }

    /** Bytes until the next packet starts. */
    int rest() {
        return inside == 0 ? 0 : PACKET - inside;
    }

    /**
     * @return whether the time has changed
     */
    boolean read(byte[] data, int from, int count) {
        long before = time;
        boolean first = last < 0;
        for (int i = from; i < from + count; ) {
            if (inside < packet.length) packet[inside] = data[i];
            if (inside == packet.length - 1) packet();
            // Skips the content, which is most of it.
            int step = inside < packet.length ? 1 : Math.min(PACKET - inside, from + count - i);
            i += step;
            inside = (inside + step) % PACKET;
        }
        return time != before || first && last >= 0;
    }

    private void packet() {
        boolean clock =
                packet[0] == 0x47
                        && (packet[3] & 0x20) != 0
                        && packet[4] >= 7
                        && (packet[5] & 0x10) != 0;
        if (!clock) return;
        int id = (packet[1] & 0x1f) << 8 | packet[2] & 0xff;
        // Several programmes in one stream have a clock each.
        if (source < 0) source = id;
        long ticks = 0;
        for (int i = 6; i < 10; i++) ticks = ticks << 8 | packet[i] & 0xff;
        long now = (ticks << 1 | packet[10] >> 7 & 1) / 90;
        if (id != source) {
            if (last < 0 || Math.abs(now - last) > JUMP) return;
            source = id;
        }
        if (last >= 0 && now > last && now - last <= JUMP) time += now - last;
        last = now;
    }
}
