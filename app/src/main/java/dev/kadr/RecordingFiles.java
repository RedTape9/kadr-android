package dev.kadr;

import android.content.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.system.ErrnoException;
import android.system.Os;

import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Creates and removes the files of recordings: in the app's own folder, or in one the user has
 * chosen, for example on a memory card. Every method blocks.
 */
final class RecordingFiles {
    private final Context context;

    RecordingFiles(Context context) {
        this.context = context;
    }

    /** The app's own folder, which file managers and computers can reach. */
    static File folder(Context context) {
        File shared = context.getExternalFilesDir("recordings");
        File folder = shared == null ? new File(context.getFilesDir(), "recordings") : shared;
        folder.mkdirs();
        return folder;
    }

    /** An open file and its address. */
    record Created(Uri uri, ParcelFileDescriptor file) {}

    /**
     * @param tree folder chosen by the user, or empty
     * @param title without an ending
     */
    Created create(String tree, String title, String extension) throws IOException {
        if (!tree.isEmpty())
            try {
                return inTree(Uri.parse(tree), title + "." + extension);
            } catch (IOException | RuntimeException gone) {
                // The card may have been taken out. A recording elsewhere is better than none.
            }
        File folder = folder(context);
        File file = new File(folder, title + "." + extension);
        for (int i = 2; !file.createNewFile(); i++) {
            if (i > 1000) throw new IOException();
            file = new File(folder, title + " (" + i + ")." + extension);
        }
        return new Created(
                RecordingProvider.uri(context, file.getName()),
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_WRITE_ONLY));
    }

    private Created inTree(Uri tree, String name) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        Uri parent =
                DocumentsContract.buildDocumentUriUsingTree(
                        tree, DocumentsContract.getTreeDocumentId(tree));
        Uri created =
                DocumentsContract.createDocument(
                        resolver, parent, "application/octet-stream", name);
        if (created == null) throw new IOException();
        ParcelFileDescriptor file = resolver.openFileDescriptor(created, "w");
        if (file == null) throw new IOException();
        return new Created(created, file);
    }

    /** Free bytes where an open file is, or -1 if that cannot be told. */
    static long free(ParcelFileDescriptor file) {
        try {
            var place = Os.fstatvfs(file.getFileDescriptor());
            return place.f_bavail * place.f_frsize;
        } catch (ErrnoException | RuntimeException unknown) {
            return -1;
        }
    }

    /** Free bytes in the app's own folder. */
    static long free(Context context) {
        return folder(context).getUsableSpace();
    }

    /** Makes a file the player has written there itself part of the folder. */
    static Uri adopt(Context context, String path) {
        return RecordingProvider.uri(context, new File(path).getName());
    }

    long size(String address) {
        Uri uri = Uri.parse(address);
        File own = RecordingProvider.file(context, uri);
        if (own != null) return own.length();
        try (ParcelFileDescriptor file = context.getContentResolver().openFileDescriptor(uri, "r")) {
            return file == null ? 0 : Math.max(0, file.getStatSize());
        } catch (IOException | RuntimeException gone) {
            return 0;
        }
    }

    void delete(String address) {
        Uri uri = Uri.parse(address);
        File own = RecordingProvider.file(context, uri);
        if (own != null) {
            own.delete();
            return;
        }
        try {
            DocumentsContract.deleteDocument(context.getContentResolver(), uri);
        } catch (IOException | RuntimeException gone) {
            // Somebody else has removed it already.
        }
    }

    /** What the files of a recording are called. */
    static String name(Recording recording) {
        String text = recording.title() + " - " + recording.channel();
        String plain = text.replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|.]+", " ").trim();
        if (plain.length() > 80) plain = plain.substring(0, 80).trim();
        return plain
                + " "
                + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.ROOT)
                        .format(new Date(recording.begun()));
    }
}
