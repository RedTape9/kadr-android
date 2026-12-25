package dev.kadr.iptv;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** Keeps what was copied, one file per beginning. */
final class Kept implements StreamCopy.Target {
    final List<String> extensions = new ArrayList<>();
    final List<ByteArrayOutputStream> files = new ArrayList<>();
    Runnable written = () -> {};

    public void begin(String extension) {
        extensions.add(extension);
        files.add(new ByteArrayOutputStream());
    }

    public void write(byte[] data, int from, int count) {
        files.get(files.size() - 1).write(data, from, count);
        written.run();
    }

    byte[] file(int index) {
        return files.get(index).toByteArray();
    }
}
