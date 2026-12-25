package dev.kadr;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Preview pictures, kept across restarts up to a limited size. */
final class Thumbnails {
    private static final int WIDTH = 320, HEIGHT = 200;
    private static final long DISK = 64L << 20;
    private static final int MEMORY = 16 << 20;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Workers.single();
    private final Context context;
    private final FileCache saved;
    // Opening an unreadable file again and again would keep the others waiting.
    private final Set<String> failed = ConcurrentHashMap.newKeySet();
    private final LruCache<String, Bitmap> recent =
            new LruCache<>(MEMORY) {
                protected int sizeOf(String uri, Bitmap picture) {
                    return picture.getByteCount();
                }
            };

    Thumbnails(Context context) {
        this.context = context;
        saved = new FileCache(new File(context.getNoBackupFilesDir(), "thumbnails"), DISK);
    }

    /** Shows a placeholder until the picture is there. The view may be reused meanwhile. */
    void show(ImageView view, String uri) {
        view.setTag(uri);
        Bitmap known = recent.get(uri);
        if (known != null) {
            show(view, known);
            return;
        }
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setImageResource(R.drawable.ic_play);
        if (view.getContext() instanceof Screen screen)
            view.setColorFilter(screen.palette.quiet());
        if (!uri.startsWith("content://") || failed.contains(uri)) return;
        worker.execute(
                () -> {
                    if (!uri.equals(view.getTag())) return;
                    Bitmap picture = load(uri);
                    if (picture == null) {
                        failed.add(uri);
                        return;
                    }
                    recent.put(uri, picture);
                    main.post(
                            () -> {
                                if (uri.equals(view.getTag())) show(view, picture);
                            });
                });
    }

    private static void show(ImageView view, Bitmap picture) {
        view.clearColorFilter();
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImageBitmap(picture);
    }

    void forget(String uri) {
        recent.remove(uri);
        worker.execute(() -> saved.remove(uri));
    }

    private Bitmap load(String uri) {
        byte[] data = saved.read(uri);
        Bitmap known = data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length);
        if (known != null) return known;
        Bitmap picture = extract(Uri.parse(uri));
        if (picture != null) save(uri, picture);
        return picture;
    }

    private void save(String uri, Bitmap picture) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        picture.compress(Bitmap.CompressFormat.JPEG, 80, out);
        try {
            saved.write(uri, out.toByteArray());
        } catch (IOException full) {
            /* The picture is made again next time. */
        }
    }

    private Bitmap extract(Uri uri) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, uri);
            return reader.getScaledFrameAtTime(
                    -1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, WIDTH, HEIGHT);
        } catch (RuntimeException unknownFormat) {
            return null; // LibVLC may still play it.
        } finally {
            FileDetails.close(reader);
        }
    }
}
