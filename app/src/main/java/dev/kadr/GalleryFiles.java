package dev.kadr;

import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;

import java.io.*;

/** Puts new pictures and videos where the gallery finds them. */
final class GalleryFiles {
    static final String FOLDER = "Kadr";

    interface Writer {
        void write(ParcelFileDescriptor file) throws IOException;
    }

    private GalleryFiles() {}

    /** Before Android 10 an app has to ask before it may add something. */
    static boolean allowed(Context context) {
        return Build.VERSION.SDK_INT >= 29
                || context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        == PackageManager.PERMISSION_GRANTED;
    }

    static String folder(boolean video) {
        return (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES)
                + "/"
                + FOLDER;
    }

    /** Leaves nothing behind if writing fails. */
    static Uri save(Context context, String name, String mime, Writer writer)
            throws IOException {
        boolean video = mime.startsWith("video/");
        ContentResolver resolver = context.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, folder(video));
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        } else values.put(MediaStore.MediaColumns.DATA, path(video, name));
        Uri target =
                resolver.insert(
                        video
                                ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        values);
        if (target == null) throw new IOException("No entry");
        try {
            try (ParcelFileDescriptor file = resolver.openFileDescriptor(target, "rw")) {
                if (file == null) throw new IOException("No file");
                writer.write(file);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(target, done, null, null);
            }
            return target;
        } catch (IOException | RuntimeException failed) {
            resolver.delete(target, null, null);
            throw failed;
        }
    }

    @SuppressWarnings("deprecation")
    private static String path(boolean video, String name) throws IOException {
        File folder = new File(Environment.getExternalStorageDirectory(), folder(video));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder");
        File file = new File(folder, name);
        int dot = name.lastIndexOf('.');
        for (int i = 2; file.exists(); i++)
            file =
                    new File(
                            folder, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        return file.getPath();
    }
}
