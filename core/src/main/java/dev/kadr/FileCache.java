package dev.kadr;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

/** Small files in one directory. The least recently used ones go when it grows too large. */
public final class FileCache {
    private final File directory;
    private final long limit;
    private long size = -1;

    public FileCache(File directory, long limit) {
        this.directory = directory;
        this.limit = limit;
    }

    /** Null if there is nothing for the key. */
    public synchronized byte[] read(String key) {
        File file = file(key);
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            byte[] data = new byte[(int) in.length()];
            in.readFully(data);
            file.setLastModified(System.currentTimeMillis());
            return data;
        } catch (IOException absent) {
            return null;
        }
    }

    public synchronized void write(String key, byte[] data) throws IOException {
        File file = file(key), draft = new File(directory, "draft");
        directory.mkdirs();
        draft.delete(); // left behind if the app was stopped while writing
        measure();
        try (OutputStream out = new FileOutputStream(draft)) {
            out.write(data);
        }
        long replaced = file.length();
        if (!draft.renameTo(file)) throw new IOException("Cannot store file");
        size += file.length() - replaced;
        if (size > limit) trim();
    }

    public synchronized void remove(String key) {
        File file = file(key);
        long length = file.length();
        measure();
        if (file.delete()) size -= length;
    }

    /** Makes some more room than needed, so that not every write has to. */
    private void trim() {
        List<File> files = new ArrayList<>(Arrays.asList(files()));
        Map<File, Long> used = new HashMap<>();
        for (File file : files) used.put(file, file.lastModified());
        files.sort(Comparator.comparing(used::get));
        for (File file : files) {
            if (size <= limit * 4 / 5) return;
            long length = file.length();
            if (file.delete()) size -= length;
        }
    }

    private void measure() {
        if (size >= 0) return;
        size = 0;
        for (File file : files()) size += file.length();
    }

    private File[] files() {
        File[] files = directory.listFiles();
        return files == null ? new File[0] : files;
    }

    /** Addresses may be long, private and full of special characters. */
    private File file(String key) {
        try {
            byte[] hash =
                    MessageDigest.getInstance("SHA-256")
                            .digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder();
            for (byte b : hash) name.append(String.format(Locale.ROOT, "%02x", b));
            return new File(directory, name.toString());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
