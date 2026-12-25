package dev.kadr;

import android.graphics.*;
import android.util.LruCache;
import android.widget.ImageView;

import dev.kadr.sources.*;

/** Small pictures of videos on servers. */
final class Posters {
    private static final int LARGEST = 8 << 20;
    private static final int SIZE = 160;
    private static final int KEPT = 120;
    private final LruCache<String, Bitmap> images = new LruCache<>(KEPT);
    private final Network network;

    Posters(Network network) {
        this.network = network;
    }

    /** Leaves the view alone if there is no picture. */
    void show(ImageView view, long server, String image) {
        String key = server + " " + image;
        Bitmap known = images.get(key);
        if (known != null) {
            show(view, known);
            return;
        }
        // Once it is part of the list.
        view.post(() -> load(view, server, image, key));
    }

    private void load(ImageView view, long server, String image, String key) {
        network.start(
                new NetworkListener<Bitmap>() {
                    public void done(Bitmap picture) {
                        if (picture == null) return;
                        images.put(key, picture);
                        show(view, picture);
                    }

                    public void failed(SourceException failure) {}
                },
                task -> {
                    // It has scrolled out of sight.
                    if (!view.isAttachedToWindow()) return null;
                    try (Content.Part part = network.source(server).image(image).open(0, task)) {
                        return decode(Web.bytes(part.in(), LARGEST));
                    }
                });
    }

    private static Bitmap decode(byte[] bytes) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize =
                Integer.highestOneBit(
                        Math.max(1, Math.max(options.outWidth, options.outHeight) / SIZE));
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private static void show(ImageView view, Bitmap picture) {
        view.clearColorFilter();
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        view.setImageBitmap(picture);
    }
}
