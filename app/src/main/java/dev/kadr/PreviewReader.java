package dev.kadr;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;
import android.util.LruCache;

import java.io.IOException;
import java.util.*;
import java.util.function.Consumer;

/** Reads small pictures of a video on a thread of its own; only the latest wish counts. */
class PreviewReader {
    private static final int CACHE_BYTES = 12 * 1024 * 1024;
    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LruCache<String, Bitmap> cache =
            new LruCache<>(CACHE_BYTES) {
                @Override
                protected int sizeOf(String key, Bitmap image) {
                    return image.getByteCount();
                }
            };
    private HandlerThread thread;
    private Handler worker;
    // Only used on the worker.
    private MediaMetadataRetriever reader;
    private String open;

    PreviewReader(Context context) {
        this.context = context;
    }

    /**
     * @param result gets the picture on the main thread, or null if there is none; not called if
     *     another wish follows before
     */
    void read(
            String uri,
            long time,
            int width,
            int height,
            MediaOptions options,
            Consumer<Bitmap> result) {
        String key = uri + "\n" + time;
        Bitmap known = cache.get(key);
        if (worker != null) worker.removeCallbacksAndMessages(null);
        main.removeCallbacksAndMessages(null);
        if (known != null) {
            result.accept(known);
            return;
        }
        if (thread == null) {
            thread = new HandlerThread("previews", android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start();
            worker = new Handler(thread.getLooper());
        }
        worker.post(
                () -> {
                    Bitmap image = frame(uri, time, width, height, options);
                    if (image != null) cache.put(key, image);
                    main.post(() -> result.accept(image));
                });
    }

    /** Null if Android cannot read this video; LibVLC plays more formats. */
    Bitmap frame(String uri, long time, int width, int height, MediaOptions options) {
        try {
            if (!uri.equals(open)) open(uri, options);
            if (reader == null) return null;
            Bitmap image =
                    reader.getScaledFrameAtTime(
                            time * 1000,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            width,
                            height);
            // Half the memory; nobody sees the difference in this size.
            return image == null ? null : image.copy(Bitmap.Config.RGB_565, false);
        } catch (RuntimeException unreadable) {
            release();
            return null;
        }
    }

    private void open(String uri, MediaOptions options) {
        release();
        open = uri;
        reader = new MediaMetadataRetriever();
        if (uri.startsWith("content://")) {
            reader.setDataSource(context, Uri.parse(uri));
            return;
        }
        Map<String, String> headers = new HashMap<>();
        if (!options.userAgent().isEmpty()) headers.put("User-Agent", options.userAgent());
        if (!options.referer().isEmpty()) headers.put("Referer", options.referer());
        reader.setDataSource(uri, headers);
    }

    private void release() {
        if (reader == null) return;
        try {
            reader.release();
        } catch (IOException | RuntimeException ignored) {
            // Nothing is read from it any more.
        }
        reader = null;
    }

    /** Runs the action on the main thread after everything that was asked for before. */
    void idle(Runnable action) {
        if (worker == null) main.post(action);
        else worker.post(() -> main.post(action));
    }

    /** Frees decoder and file; the pictures stay until the player closes. */
    void rest() {
        if (worker == null) return;
        worker.removeCallbacksAndMessages(null);
        worker.post(
                () -> {
                    release();
                    open = null;
                });
    }

    void close() {
        main.removeCallbacksAndMessages(null);
        rest();
        if (thread != null) thread.quitSafely();
        cache.evictAll();
    }
}
