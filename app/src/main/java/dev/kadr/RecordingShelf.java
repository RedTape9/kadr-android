package dev.kadr;

import android.os.ParcelFileDescriptor;

import dev.kadr.iptv.RecordingRun;

import java.io.IOException;
import java.io.OutputStream;

/** Keeps the parts of one recording together. Belongs to the thread that records. */
final class RecordingShelf implements RecordingRun.Shelf {
    private final Kadr app;
    private final RecordingFiles files;
    private final Recording recording;
    private final String tree;
    private RecordingFiles.Created last;

    /**
     * @param tree folder chosen by the user, or empty
     */
    RecordingShelf(Kadr app, Recording recording, String tree) {
        this.app = app;
        this.recording = recording;
        this.tree = tree;
        files = new RecordingFiles(app);
    }

    public OutputStream create(String extension) throws IOException {
        last = files.create(tree, RecordingFiles.name(recording), extension);
        app.iptv.recordings().addPart(recording.id(), last.uri().toString());
        return new ParcelFileDescriptor.AutoCloseOutputStream(last.file());
    }

    public void discard() {
        String uri = last.uri().toString();
        app.iptv.recordings().removePart(recording.id(), uri);
        files.delete(uri);
    }

    public long free() {
        if (last != null && last.file().getFileDescriptor().valid())
            return RecordingFiles.free(last.file());
        return tree.isEmpty() ? RecordingFiles.free(app) : -1;
    }
}
