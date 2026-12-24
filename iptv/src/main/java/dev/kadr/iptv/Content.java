package dev.kadr.iptv;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Where a list or guide comes from: a server, a local file or pasted text. */
public interface Content {
    /** The caller closes the stream. */
    InputStream open(Task task) throws IOException;

    static Content text(String text) {
        return task -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
