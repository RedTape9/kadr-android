package dev.kadr;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.os.storage.StorageManager;

import java.io.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Behaves like the app of a cloud service. It runs in the process of the tests' own app and thus
 * knows nothing of Kadr. "seekable" loads what is asked for, "pipe" sends from beginning to end.
 */
public final class CloudProvider extends ContentProvider {
    static final Uri ROOT = Uri.parse("content://dev.kadr.test.cloud");
    static final String SERVED = "served";

    /** Players have no reason to read what follows the video, but a copy would contain it. */
    static final long SIZE = 200 << 20;

    private final AtomicLong served = new AtomicLong();
    private byte[] video;
    private Handler worker;

    @Override
    public boolean onCreate() {
        return true;
    }

    private synchronized void prepare() throws IOException {
        if (video != null) return;
        try (InputStream in = getContext().getAssets().open("tracks.mkv")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) >= 0; ) all.write(buffer, 0, count);
            video = all.toByteArray();
        }
        HandlerThread thread = new HandlerThread("cloud");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Only for reading");
        try {
            prepare();
            if ("pipe".equals(uri.getLastPathSegment()))
                return openPipeHelper(uri, "video/x-matroska", null, video, CloudProvider::send);
            served.set(0);
            return getContext()
                    .getSystemService(StorageManager.class)
                    .openProxyFileDescriptor(
                            ParcelFileDescriptor.MODE_READ_ONLY, new Remote(), worker);
        } catch (IOException failure) {
            throw new FileNotFoundException(failure.getMessage());
        }
    }

    private static void send(
            ParcelFileDescriptor to, Uri uri, String type, Bundle options, byte[] data) {
        try (OutputStream out = new FileOutputStream(to.getFileDescriptor())) {
            out.write(data);
        } catch (IOException closed) {
            // The player has seen enough.
        }
    }

    private final class Remote extends ProxyFileDescriptorCallback {
        @Override
        public long onGetSize() {
            return SIZE;
        }

        @Override
        public int onRead(long offset, int size, byte[] data) {
            int count = (int) Math.max(0, Math.min(size, SIZE - offset));
            java.util.Arrays.fill(data, 0, count, (byte) 0);
            if (offset < video.length)
                System.arraycopy(
                        video,
                        (int) offset,
                        data,
                        0,
                        (int) Math.min(count, video.length - offset));
            served.addAndGet(count);
            return count;
        }

        @Override
        public void onRelease() {}
    }

    @Override
    public Bundle call(String method, String argument, Bundle extras) {
        Bundle answer = new Bundle();
        answer.putLong(SERVED, served.get());
        return answer;
    }

    @Override
    public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return "video/x-matroska";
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
