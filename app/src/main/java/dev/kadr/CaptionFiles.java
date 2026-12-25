package dev.kadr;

import android.content.Context;
import android.net.Uri;

import java.io.*;
import java.util.UUID;

/** Subtitle files the app keeps for good, unlike those in the cache. */
final class CaptionFiles {
    static final int MAX_BYTES = 8 << 20;

    private CaptionFiles() {}

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "subtitles");
    }

    /** Writes the file and describes it. Blocks. */
    static CaptionDeck.Source keep(Context context, String name, String language, byte[] data)
            throws IOException {
        File folder = folder(context);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder");
        return write(folder, name, language, data, true);
    }

    /** Only for now. */
    static CaptionDeck.Source borrow(Context context, String name, String language, byte[] data)
            throws IOException {
        return write(context.getCacheDir(), name, language, data, false);
    }

    private static CaptionDeck.Source write(
            File folder, String name, String language, byte[] data, boolean kept)
            throws IOException {
        // The name of the file comes from strangers and must not decide about the place.
        File file = new File(folder, "captions-" + UUID.randomUUID() + Controls.suffix(name));
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
        return new CaptionDeck.Source(Uri.fromFile(file).toString(), name, language, kept);
    }

    /** Reads a file of the app or of a folder of the library. Blocks. */
    static byte[] read(Context context, String address) throws IOException {
        Uri uri = Uri.parse(address);
        try (InputStream in =
                "file".equals(uri.getScheme())
                        ? new FileInputStream(own(context, uri))
                        : context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("No content");
            return RemoteText.bytes(in, MAX_BYTES);
        } catch (RuntimeException denied) {
            throw new IOException("Not readable");
        }
    }

    private static File own(Context context, Uri uri) throws IOException {
        File file = new File(String.valueOf(uri.getPath())).getCanonicalFile();
        File parent = file.getParentFile();
        if (folder(context).getCanonicalFile().equals(parent)
                || context.getCacheDir().getCanonicalFile().equals(parent)) return file;
        throw new IOException("Foreign file");
    }

    /** Removes what was kept for a video. */
    static void forget(Kadr app, String video) {
        for (CaptionDeck.Source source : app.captions.kept(video))
            if (source.kept()) new File(String.valueOf(Uri.parse(source.uri()).getPath())).delete();
        app.captions.forget(video);
    }
}
