package dev.kadr;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.os.storage.StorageManager;

import java.io.*;

/**
 * Hands sealed videos to the engine and to Android's media classes, decrypted while they are
 * read. Not exported, and closed while the private area is locked.
 */
public final class PrivateProvider extends ContentProvider {
    private HandlerThread thread;

    static Uri uri(Context context, String id) {
        return new Uri.Builder()
                .scheme(ContentResolver.SCHEME_CONTENT)
                .authority(authority(context))
                .appendPath(id)
                .build();
    }

    private static String authority(Context context) {
        return context.getPackageName() + ".private";
    }

    /** The id of a sealed video, or null for other addresses. */
    static String id(Context context, String uri) {
        String start = "content://" + authority(context) + "/";
        return uri.startsWith(start) ? uri.substring(start.length()) : null;
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        Privacy privacy = ((Kadr) getContext().getApplicationContext()).privacy;
        if (!"r".equals(mode) || !privacy.unlocked()) throw new FileNotFoundException();
        try {
            SealedFile file = privacy.open(id(getContext(), uri.toString()));
            return getContext()
                    .getSystemService(StorageManager.class)
                    .openProxyFileDescriptor(
                            ParcelFileDescriptor.MODE_READ_ONLY,
                            new SealedProxy(file),
                            new Handler(looper()));
        } catch (IOException unreadable) {
            throw new FileNotFoundException();
        }
    }

    private synchronized Looper looper() {
        if (thread == null) {
            thread = new HandlerThread("private-reader");
            thread.start();
        }
        return thread.getLooper();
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
