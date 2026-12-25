package dev.kadr;

import java.io.IOException;

/**
 * Tells video files apart by their size and both ends, the way OpenSubtitles does: the sum of the
 * size and of all 64-bit numbers in the first and last 64 KiB.
 */
public final class FileHash {
    public static final int PART = 1 << 16;

    /** Reads from any place of a file. */
    public interface Reader {
        /** Fills the whole array or fails. */
        void read(long position, byte[] to) throws IOException;
    }

    private FileHash() {}

    /** 16 hexadecimal digits, or empty if the file is too small. */
    public static String of(long size, Reader reader) throws IOException {
        if (size < PART) return "";
        byte[] part = new byte[PART];
        reader.read(0, part);
        long hash = size + sum(part);
        reader.read(size - PART, part);
        return String.format(java.util.Locale.ROOT, "%016x", hash + sum(part));
    }

    private static long sum(byte[] data) {
        long result = 0;
        for (int i = 0; i < data.length; i += 8) {
            long number = 0;
            for (int j = 7; j >= 0; j--) number = number << 8 | data[i + j] & 0xff;
            result += number;
        }
        return result;
    }
}
