package dev.kadr;

import android.net.Uri;
import android.os.ParcelFileDescriptor;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Text tracks inside files on this device and on saved servers. On servers only if the file says
 * where the text is, because searching would take thousands of requests. Streams are left to the
 * engine: many of their servers allow a single connection only.
 */
final class InsideTracks {
    private static final String NAME = "inside:";

    private InsideTracks() {}

    static boolean possible(String uri) {
        return uri.startsWith("content://") || SourceAddress.parse(uri) != null;
    }

    static String name(int index) {
        return NAME + index;
    }

    /** The place among the subtitle tracks, or -1 for a file beside the video. */
    static int index(CaptionDeck.Source source) {
        return source != null && source.uri().startsWith(NAME)
                ? Integer.parseInt(source.uri().substring(NAME.length()))
                : -1;
    }

    private interface Work {
        void run(TextTracks tracks) throws IOException;
    }

    /** Files that cannot be read this way are no problem; the engine may still know them. */
    private static void open(Kadr app, String uri, Work work) {
        try {
            SourceAddress remote = SourceAddress.parse(uri);
            if (remote == null) local(app, uri, work);
            else remote(app, remote, work);
        } catch (IOException | RuntimeException unreadable) {
            /* What was found so far stays. */
        }
    }

    private static void work(TextTracks tracks, Work work) throws IOException {
        if (tracks != null) work.run(tracks);
    }

    private static void local(Kadr app, String uri, Work work) throws IOException {
        try (ParcelFileDescriptor file =
                        app.getContentResolver().openFileDescriptor(Uri.parse(uri), "r");
                FileInputStream in = new FileInputStream(file.getFileDescriptor())) {
            FileChannel channel = in.getChannel();
            work(
                    TextTracks.open(
                            new TextTracks.Source() {
                                public long size() throws IOException {
                                    return channel.size();
                                }

                                public int read(long position, byte[] to) throws IOException {
                                    return channel.read(ByteBuffer.wrap(to), position);
                                }
                            }),
                    work);
        }
    }

    private static void remote(Kadr app, SourceAddress video, Work work) throws IOException {
        Task task = new Task();
        Content content = app.network.content(video, task);
        if (content == null) return;
        try (RangeReader reader = new RangeReader(content, task)) {
            work(
                    TextTracks.open(
                            new TextTracks.Source() {
                                public long size() throws IOException {
                                    return reader.size();
                                }

                                public int read(long position, byte[] to) throws IOException {
                                    return reader.read(position, to);
                                }
                            }),
                    work);
        }
    }

    /** All subtitle tracks, also those that are pictures; empty if unknown. Blocks. */
    static List<TextTracks.Info> list(Kadr app, String uri) {
        List<TextTracks.Info> found = new ArrayList<>();
        boolean remote = SourceAddress.parse(uri) != null;
        open(
                app,
                uri,
                tracks -> {
                    List<TextTracks.Info> all = new ArrayList<>();
                    for (TextTracks.Info info : tracks.infos())
                        all.add(
                                remote && info.text() && !tracks.indexed(info.index())
                                        ? info.withoutText()
                                        : info);
                    found.addAll(all);
                });
        return found;
    }

    /** Blocks until everything was found or nobody wants more. */
    static void read(
            Kadr app,
            String uri,
            int index,
            long near,
            BooleanSupplier going,
            TextTracks.Listener listener) {
        open(
                app,
                uri,
                tracks -> {
                    if (index < tracks.infos().size()) tracks.read(index, near, going, listener);
                });
    }
}
