package dev.kadr;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Text tracks inside files on this device. Streams are left to the engine: finding the text would
 * take thousands of requests, and many servers allow a single connection only.
 */
final class InsideTracks {
    private static final String NAME = "inside:";

    private InsideTracks() {}

    static boolean possible(String uri) {
        return uri.startsWith("content://");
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
    private static void open(Context context, String uri, Work work) {
        try (ParcelFileDescriptor file =
                        context.getContentResolver().openFileDescriptor(Uri.parse(uri), "r");
                FileInputStream in = new FileInputStream(file.getFileDescriptor())) {
            FileChannel channel = in.getChannel();
            TextTracks tracks =
                    TextTracks.open(
                            new TextTracks.Source() {
                                public long size() throws IOException {
                                    return channel.size();
                                }

                                public int read(long position, byte[] to) throws IOException {
                                    return channel.read(ByteBuffer.wrap(to), position);
                                }
                            });
            if (tracks != null) work.run(tracks);
        } catch (IOException | RuntimeException unreadable) {
            /* What was found so far stays. */
        }
    }

    /** All subtitle tracks, also those that are pictures; empty if unknown. Blocks. */
    static List<TextTracks.Info> list(Context context, String uri) {
        List<List<TextTracks.Info>> found = new java.util.ArrayList<>(List.of(List.of()));
        open(context, uri, tracks -> found.set(0, tracks.infos()));
        return found.get(0);
    }

    /** Blocks until everything was found or nobody wants more. */
    static void read(
            Context context,
            String uri,
            int index,
            long near,
            BooleanSupplier going,
            TextTracks.Listener listener) {
        open(
                context,
                uri,
                tracks -> {
                    if (index < tracks.infos().size()) tracks.read(index, near, going, listener);
                });
    }
}
