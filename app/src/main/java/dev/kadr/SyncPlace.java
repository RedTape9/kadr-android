package dev.kadr;

import android.content.Context;
import android.net.Uri;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.io.IOException;

/**
 * Where the devices meet.
 *
 * @param server saved WebDAV server, or 0 for a file
 * @param file content:// address, or empty for a server
 * @param label to show
 */
record SyncPlace(long server, String file, String label) {
    private static final String NAME = "kadr-sync.json";

    /** Blocks. */
    Syncer.Store open(Context context, Network network) throws IOException {
        if (server == 0) return new SharedDocument(context.getContentResolver(), Uri.parse(file));
        WebDavFile remote = network.file(server, NAME);
        return new Syncer.Store() {
            public Syncer.Copy read() throws IOException {
                WebDavFile.Copy copy = remote.read(new Task());
                return copy == null ? null : new Syncer.Copy(copy.text(), copy.version());
            }

            public boolean write(String text, Syncer.Copy known) throws IOException {
                WebDavFile.Copy copy =
                        known == null ? null : new WebDavFile.Copy(known.text(), known.version());
                return remote.write(text, copy, new Task());
            }
        };
    }
}
