package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.io.*;

/** The bytes of one file, wherever it is. */
public interface Content {
    /**
     * @param from where to start; check {@link Part#from}, because not every server can do that
     */
    Part open(long from, Task task) throws SourceException;

    /**
     * An open transfer.
     *
     * @param from position of the first byte
     * @param size of the whole file, or -1 if unknown
     * @param type MIME type, or empty
     * @param version changes with the file, or empty
     */
    record Part(InputStream in, long from, long size, String type, String version)
            implements Closeable {
        /** Reads and drops what comes before the position. */
        void skipTo(long position) throws IOException {
            byte[] waste = new byte[1 << 16];
            for (long left = position - from; left > 0; ) {
                int read = in.read(waste, 0, (int) Math.min(waste.length, left));
                if (read < 0) throw new EOFException();
                left -= read;
            }
        }

        public void close() {
            try {
                in.close();
            } catch (IOException | RuntimeException ignored) {
                // Nothing left to lose.
            }
        }
    }
}
