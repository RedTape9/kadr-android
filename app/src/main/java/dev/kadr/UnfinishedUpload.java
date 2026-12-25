package dev.kadr;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** The encrypted text that is on its way to the shared storage. */
final class UnfinishedUpload implements MendingStore.Slot {
    private static final int LARGEST = 64 << 20;
    private final File file;

    UnfinishedUpload(File folder, SyncPlace place) {
        file = new File(folder, "sync-" + SyncItem.hash(place.server() + place.file()) + ".out");
    }

    @Override
    public String read() {
        if (!file.exists()) return null;
        try (InputStream in = new FileInputStream(file)) {
            return new String(RemoteText.bytes(in, LARGEST), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return null;
        }
    }

    void clear() {
        file.delete();
    }

    @Override
    public void write(String text) throws IOException {
        if (text == null) {
            clear();
            return;
        }
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }
}
