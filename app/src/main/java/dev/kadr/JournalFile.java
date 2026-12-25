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
        String key = secrets.get(KEY);
        if (key != null && file.exists())
            try (FileInputStream in = new FileInputStream(file);
                    FileChannel channel = in.getChannel();
                    SealedFile sealed = new SealedFile(channel, Base64.getDecoder().decode(key))) {
                ByteArrayOutputStream text = new ByteArrayOutputStream();
                sealed.copy(text, done -> {});
                return SyncJournal.read(new String(text.toByteArray(), StandardCharsets.UTF_8));
            } catch (IOException | IllegalArgumentException damaged) {
                // Starts again like a new device.
            }
        return new SyncJournal(UUID.randomUUID().toString());
    }

    void write(SyncJournal journal) throws IOException {
        byte[] key = SealedFile.newKey();
        File next = new File(file.getPath() + ".new");
        try (OutputStream out = new FileOutputStream(next)) {
            byte[] text = journal.write().getBytes(StandardCharsets.UTF_8);
            SealedFile.write(new ByteArrayInputStream(text), out, key, done -> {});
        }
        secrets.put(KEY, Base64.getEncoder().encodeToString(key));
        if (!next.renameTo(file)) throw new IOException("Journal was not written");
    }

    void delete() {
        file.delete();
        secrets.remove(KEY);
    }
}
