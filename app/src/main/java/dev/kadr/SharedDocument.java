package dev.kadr;

import android.content.ContentResolver;
import android.net.Uri;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** A file the user has picked with Android's own dialog, wherever that leads. */
final class SharedDocument implements Syncer.Store {
    private static final int LARGEST = 64 << 20;
    private final ContentResolver resolver;
    private final Uri file;

    SharedDocument(ContentResolver resolver, Uri file) {
        this.resolver = resolver;
        this.file = file;
    }

    @Override
    public Syncer.Copy read() throws IOException {
        try (InputStream in = resolver.openInputStream(file)) {
            if (in == null) throw new IOException("No content");
            String text = new String(RemoteText.bytes(in, LARGEST), StandardCharsets.UTF_8);
            // Android creates new files empty.
            return text.isEmpty() ? null : new Syncer.Copy(text, "");
        } catch (RuntimeException denied) {
            throw new IOException("Not readable");
        }
    }

    /** Such files have no versions, so it can only be compared shortly before. */
    @Override
    public boolean write(String text, Syncer.Copy replaced) throws IOException {
        Syncer.Copy now = read();
        if (now == null ? replaced != null : !now.equals(replaced)) return false;
        try (OutputStream out = resolver.openOutputStream(file, "wt")) {
            if (out == null) throw new IOException("No content");
            out.write(text.getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (RuntimeException denied) {
            throw new IOException("Not writable");
        }
    }
}
