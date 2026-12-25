package dev.kadr;

import java.io.InputStream;
import java.util.*;

/**
 * Repeats a short MPEG transport stream so that time goes on as on a real channel. Without that a
 * player would have to start anew with every repetition.
 */
final class EndlessChannel extends InputStream {
    private static final int PACKET = 188;
    private static final long WRAP = 1L << 33;
    private final byte[] data;
    private final long length;
    private final Map<Integer, Integer> counted = new HashMap<>();
    private final byte[] packet = new byte[PACKET];
    private int next, at = PACKET;
    private long shift;

    /**
     * @param length of the sample in units of 90 kHz
     */
    EndlessChannel(byte[] data, long length) {
        if (data.length % PACKET != 0) throw new IllegalArgumentException("Not whole packets");
        this.data = data;
        this.length = length;
    }

    private void advance() {
        if (next == data.length) {
            next = 0;
            shift = (shift + length) % WRAP;
        }
        System.arraycopy(data, next, packet, 0, PACKET);
        next += PACKET;
        at = 0;
        int pid = (packet[1] & 0x1f) << 8 | packet[2] & 0xff;
        boolean payload = (packet[3] & 0x10) != 0, extra = (packet[3] & 0x20) != 0;
        if (payload && pid != 0x1fff) {
            int count = counted.merge(pid, 1, Integer::sum) - 1;
            packet[3] = (byte) (packet[3] & 0xf0 | count & 0xf);
        }
        int start = 4;
        if (extra) {
            int size = packet[4] & 0xff;
            if (size >= 7 && (packet[5] & 0x10) != 0) clock();
            start += 1 + size;
        }
        if (payload && (packet[1] & 0x40) != 0 && start + 19 <= PACKET) stamps(start);
    }

    /** Program clock reference: 33 bits in units of 90 kHz, then a finer part that stays. */
    private void clock() {
        long value = 0;
        for (int i = 6; i < 10; i++) value = value << 8 | packet[i] & 0xff;
        value = value << 1 | packet[10] >> 7 & 1;
        value = (value + shift) % WRAP;
        for (int i = 9; i >= 6; i--) packet[i] = (byte) (value >> 1 + 8 * (9 - i));
        packet[10] = (byte) (packet[10] & 0x7f | (value & 1) << 7);
    }

    private void stamps(int start) {
        boolean begins = packet[start] == 0 && packet[start + 1] == 0 && packet[start + 2] == 1;
        if (!begins) return;
        int flags = packet[start + 7] >> 6 & 3;
        if (flags >= 2) stamp(start + 9);
        if (flags == 3) stamp(start + 14);
    }

    /** 33 bits, spread over five bytes with marks between them. */
    private void stamp(int i) {
        long value =
                (long) (packet[i] >> 1 & 7) << 30
                        | (packet[i + 1] & 0xffL) << 22
                        | (packet[i + 2] >> 1 & 0x7fL) << 15
                        | (packet[i + 3] & 0xffL) << 7
                        | packet[i + 4] >> 1 & 0x7fL;
        value = (value + shift) % WRAP;
        packet[i] = (byte) (packet[i] & 0xf1 | value >> 30 << 1);
        packet[i + 1] = (byte) (value >> 22);
        packet[i + 2] = (byte) (value >> 15 << 1 | 1);
        packet[i + 3] = (byte) (value >> 7);
        packet[i + 4] = (byte) (value << 1 | 1);
    }

    @Override
    public int read() {
        if (at == PACKET) advance();
        return packet[at++] & 0xff;
    }

    @Override
    public int read(byte[] to, int offset, int size) {
        if (size == 0) return 0;
        if (at == PACKET) advance();
        int count = Math.min(size, PACKET - at);
        System.arraycopy(packet, at, to, offset, count);
        at += count;
        return count;
    }
}
