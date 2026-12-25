package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.io.*;

/**
 * Reads pieces from any place of a content. Short ways forward are read over, because every new
 * request takes longer than that. Sources that always start at the beginning are refused.
 */
public final class RangeReader implements Closeable {
    private static final int NEAR = 128 << 10;
    private final Content content;
    private final Task task;
    private Content.Part part;
    private long at;

    public RangeReader(Content content, Task task) {
        this.content = content;
        this.task = task;
    }

    private void open(long position) throws IOException {
        close();
        part = content.open(position, task);
        at = position;
        if (part.from() == position && part.size() >= 0) return;
        close();
        throw new SourceException(SourceException.Reason.UNSUPPORTED);
    }

    public long size() throws IOException {
        if (part == null) open(0);
        return part.size();
    }

    /** Returns how many bytes were read, or -1 behind the end. */
    public int read(long position, byte[] to) throws IOException {
        if (part == null || position < at || position - at > NEAR) open(position);
        byte[] waste = new byte[1 << 14];
        while (at < position) {
            int read = part.in().read(waste, 0, (int) Math.min(waste.length, position - at));
            if (read < 0) return -1;
            at += read;
        }
        int count = 0;
        while (count < to.length) {
            int read = part.in().read(to, count, to.length - count);
            if (read < 0) break;
            count += read;
        }
        at += count;
        return count == 0 ? -1 : count;
    }

    @Override
    public void close() {
        if (part != null) part.close();
        part = null;
    }
}
