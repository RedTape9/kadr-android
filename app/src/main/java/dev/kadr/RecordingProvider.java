package dev.kadr;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.*;

/** Hands recordings from the app's own folder to the player. Not exported. */
public final class RecordingProvider extends ContentProvider {
    static Uri uri(Context context, String file) {
        return new Uri.Builder()
                .scheme(ContentResolver.SCHEME_CONTENT)
                .authority(authority(context))
                .appendPath(file)
                .build();
    }

    static boolean own(String address) {
        return address.startsWith("content://") && address.contains(".recordings/");
    }

    private static String authority(Context context) {
        return context.getPackageName() + ".recordings";
    }

    /** The file behind an address of this provider, or null for other addresses. */
    static File file(Context context, Uri uri) {
        if (!authority(context).equals(uri.getAuthority()) || uri.getPathSegments().size() != 1)
            return null;
        String name = uri.getPathSegments().get(0);
        return name.contains("/") || name.startsWith(".")
                ? null
                : new File(RecordingFiles.folder(context), name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File file = file(getContext(), uri);
        if (file == null || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String where, String[] args) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String where, String[] args) {
        return 0;
    }
}
