package dev.kadr;

import java.io.*;

/** Reads single numbers and short pieces from any place of a file, through a small window. */
final class FileBytes {
    /** Access to a file that is not read from start to end. */
    interface Source {
        long size() throws IOException;

        /** Returns how many bytes were read, or -1 behind the end. */
        int read(long position, byte[] to) throws IOException;
    }

    private static final int WINDOW = 8 << 10, LONGEST = 1 << 20;
    private final Source source;
    private final byte[] window = new byte[WINDOW];
    private long start;
    private int filled;
    final long size;

    FileBytes(Source source) throws IOException {
        this.source = source;
        size = source.size();
    }

    int u8(long at) throws IOException {
        if (at < start || at >= start + filled) {
            if (at < 0 || at >= size) throw new EOFException();
            start = at;
            filled = Math.max(0, source.read(at, window));
            if (filled == 0) throw new EOFException();
        }
        return window[(int) (at - start)] & 0xff;
    }

    /** A big-endian number of up to 8 bytes. */
    long number(long at, int length) throws IOException {
        long result = 0;
        for (int i = 0; i < length; i++) result = result << 8 | u8(at + i);
        return result;
    }

    byte[] bytes(long at, long length) throws IOException {
        if (length < 0 || length > LONGEST || at + length > size) throw new EOFException();
        byte[] result = new byte[(int) length];
        for (int i = 0; i < result.length; i++) result[i] = (byte) u8(at + i);
        return result;
    }
}
