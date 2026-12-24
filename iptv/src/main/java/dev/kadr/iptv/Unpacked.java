package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import org.tukaani.xz.MemoryLimitException;
import org.tukaani.xz.XZInputStream;

import java.io.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Unpacks gzip, xz and zip, recognized by their first bytes since names and headers are often
 * wrong. Limits the unpacked size, because a small archive can contain an endless file.
 */
final class Unpacked extends InputStream {
    private static final int BUFFER = 1 << 16;
    // A compressed file sent with compression has two layers.
    private static final int LAYERS = 3;
    // The strongest preset, xz -9, needs 65 MB.
    private static final int XZ_MEMORY_KB = 70_000;
    private final InputStream in;
    private final long limit;
    private final Task task;
    private long count;

    private Unpacked(InputStream in, long limit, Task task) {
        this.in = in;
        this.limit = limit;
        this.task = task;
    }

    static InputStream open(Content content, long limit, Task task) throws IOException {
        task.check();
        InputStream packed;
        try {
            packed = content.open(task);
        } catch (IptvException failure) {
            throw failure;
        } catch (IOException | RuntimeException failure) {
            throw new IptvException(Reason.UNREACHABLE);
        }
        InputStream in = new BufferedInputStream(packed, BUFFER);
        try {
            for (int i = 0; i < LAYERS; i++) {
                InputStream layer = layer(in);
                if (layer == in) break;
                in = new BufferedInputStream(layer, BUFFER);
            }
            return new Unpacked(in, limit, task);
        } catch (IOException failure) {
            packed.close();
            throw translate(failure);
        }
    }

    private static InputStream layer(InputStream in) throws IOException {
        in.mark(8);
        int[] start = new int[6];
        for (int i = 0; i < start.length; i++) start[i] = in.read();
        in.reset();
        if (start[0] == 0x1f && start[1] == 0x8b) return new GZIPInputStream(in, BUFFER);
        if (start[0] == 0xfd && start[1] == '7' && start[2] == 'z' && start[3] == 'X' && start[4] == 'Z')
            return new XZInputStream(in, XZ_MEMORY_KB);
        if (start[0] == 'P' && start[1] == 'K' && start[2] == 3 && start[3] == 4) return file(in);
        return in;
    }

    private static InputStream file(InputStream in) throws IOException {
        ZipInputStream zip = new ZipInputStream(in);
        for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
            if (!entry.isDirectory() && !entry.getName().startsWith("__MACOSX")) return zip;
        throw new IptvException(Reason.EMPTY);
    }

    private static IptvException translate(IOException failure) {
        if (failure instanceof IptvException known) return known;
        if (failure instanceof MemoryLimitException) return new IptvException(Reason.TOO_LARGE);
        return new IptvException(Reason.DAMAGED);
    }

    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
    }

    public int read(byte[] to, int from, int size) throws IOException {
        task.check();
        try {
            int read = in.read(to, from, size);
            if (read > 0) count += read;
            if (count > limit) throw new IptvException(Reason.TOO_LARGE);
            return read;
        } catch (IOException failure) {
            throw translate(failure);
        }
    }

    public void close() throws IOException {
        in.close();
    }
}
