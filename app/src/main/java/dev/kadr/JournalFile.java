package dev.kadr;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Keeps the {@link SyncJournal} encrypted. Without it the other devices are right at first. */
final class JournalFile {
    private static final String KEY = "sync.key";
    private final File file;
    private final SecretStore secrets;

    JournalFile(File folder, SecretStore secrets) {
        file = new File(folder, "sync.bin");
        this.secrets = secrets;
    }

    SyncJournal read() {
        for (String key : keys())
            try (SealedFile sealed = open(key)) {
                ByteArrayOutputStream text = new ByteArrayOutputStream();
                sealed.copy(text, done -> {});
                return SyncJournal.read(new String(text.toByteArray(), StandardCharsets.UTF_8));
            } catch (IOException | IllegalArgumentException damaged) {
                // Starts again like a new device.
            }
        return fresh();
    }

    static SyncJournal fresh() {
        return new SyncJournal(UUID.randomUUID().toString());
    }

    /** The one for the next file and the one before, as the app can end between both steps. */
    private String[] keys() {
        String saved = file.exists() ? secrets.get(KEY) : null;
        return saved == null ? new String[0] : saved.split(" ");
    }

    private SealedFile open(String key) throws IOException {
        byte[] secret = Base64.getDecoder().decode(key);
        FileChannel channel = new FileInputStream(file).getChannel();
        try {
            return new SealedFile(channel, secret);
        } catch (IOException | RuntimeException unreadable) {
            channel.close();
            throw unreadable;
        }
    }

    private boolean fits(String key) {
        try (SealedFile sealed = open(key)) {
            return true;
        } catch (IOException | IllegalArgumentException other) {
            return false;
        }
    }

    void write(SyncJournal journal) throws IOException {
        byte[] key = SealedFile.newKey();
        File next = new File(file.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(next)) {
            byte[] text = journal.write().getBytes(StandardCharsets.UTF_8);
            SealedFile.write(new ByteArrayInputStream(text), out, key, done -> {});
            out.getFD().sync();
        }
        StringBuilder saved = new StringBuilder(Base64.getEncoder().encodeToString(key));
        for (String old : keys()) if (fits(old)) saved.append(' ').append(old);
        secrets.put(KEY, saved.toString());
        if (!next.renameTo(file)) throw new IOException("Journal was not written");
    }

    void delete() {
        file.delete();
        secrets.remove(KEY);
    }
}
