package dev.kadr;

import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import dev.kadr.iptv.Http;
import dev.kadr.iptv.Task;

import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/**
 * Loads channel logos and posters into views, from the web or from files the user has shared. Keeps small versions in memory and the files in
 * the cache folder, both within limits. Addresses come from strangers, so size and dimensions are
 * checked before anything is decoded.
 */
final class Logos {
    private static final int MOST_BYTES = 2 << 20;
    private static final long MOST_PIXELS = 40_000_000;
    private static final long DISK = 40L << 20;
    private static final int WAITING = 150;
    private final Set<String> fetching = new HashSet<>();
    private final Map<String, Boolean> failed = Collections.synchronizedMap(new HashMap<>());
    private final LruCache<String, Bitmap> memory =
            new LruCache<>((int) Math.min(24 << 20, Runtime.getRuntime().maxMemory() / 12)) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };
    private final Handler main = new Handler(Looper.getMainLooper());
    private final File folder;
    private final Http http;
    private final int size;
    private final Executor loader;
    private final BooleanSupplier online;
    private final ContentResolver resolver;
    private final ImageView.ScaleType scale;
    private long written;

    /**
     * @param loader null for threads of its own
     */
    Logos(Context context, Http http, Executor loader) {
        this(context, http, loader, "logos", 96, () -> true);
    }

    /**
     * @param size of the longer side, in dp
     * @param online whether pictures may be downloaded; those already here are shown anyway
     */
    Logos(
            Context context,
            Http http,
            Executor loader,
            String name,
            int size,
            BooleanSupplier online) {
        folder = new File(context.getCacheDir(), name);
        resolver = context.getContentResolver();
        this.online = online;
        // Logos must be seen as a whole, posters fill their place.
        scale =
                name.equals("logos")
                        ? ImageView.ScaleType.FIT_CENTER
                        : ImageView.ScaleType.CENTER_CROP;
        this.size = Math.round(size * context.getResources().getDisplayMetrics().density);
        this.http = http.patience(8000);
        this.loader = loader == null ? threads() : loader;
    }

    /** The newest requests matter most; those scrolled away long ago are dropped. */
    private static Executor threads() {
        BlockingQueue<Runnable> queue =
                new LinkedBlockingDeque<>(WAITING) {
                    @Override
                    public boolean offer(Runnable task) {
                        while (!offerFirst(task)) pollLast();
                        return true;
                    }
                };
        ThreadPoolExecutor pool = new ThreadPoolExecutor(3, 3, 10, TimeUnit.SECONDS, queue);
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /** Shows the fallback until the logo is there. The view may be reused for another one. */
    void show(ImageView view, String address, int fallback) {
        view.setTag(address);
        Bitmap known = address.isEmpty() ? null : memory.get(address);
        if (known != null) {
            view.clearColorFilter();
            view.setImageBitmap(known);
            view.setScaleType(scale);
            return;
        }
        view.setImageResource(fallback);
        if (view.getContext() instanceof Screen screen)
            view.setColorFilter(screen.palette.muted());
        view.setScaleType(ImageView.ScaleType.CENTER);
        if (address.isEmpty() || failed.containsKey(address)) return;
        loader.execute(
                () -> {
                    Bitmap logo = load(address);
                    if (logo == null) {
                        if (online.getAsBoolean()) failed.put(address, true);
                        return;
                    }
                    memory.put(address, logo);
                    main.post(
                            () -> {
                                if (!address.equals(view.getTag())) return;
                                view.clearColorFilter();
                                view.setImageBitmap(logo);
                                view.setScaleType(scale);
                            });
                });
    }

    /**
     * For screens that draw logos themselves.
     *
     * @param loaded called later if the logo is not there yet but could be fetched
     * @return null while there is none
     */
    Bitmap get(String address, Runnable loaded) {
        Bitmap known = address.isEmpty() ? null : memory.get(address);
        if (known != null || address.isEmpty() || failed.containsKey(address)) return known;
        if (!fetching.add(address)) return null;
        loader.execute(
                () -> {
                    Bitmap logo = load(address);
                    if (logo == null) failed.put(address, true);
                    else memory.put(address, logo);
                    main.post(
                            () -> {
                                fetching.remove(address);
                                if (logo != null) loaded.run();
                            });
                });
        return null;
    }

    private Bitmap load(String address) {
        try {
            File file = new File(folder, name(address));
            if (file.exists()) file.setLastModified(System.currentTimeMillis());
            else download(address, file);
            Bitmap logo = decode(file);
            if (logo == null) file.delete();
            return logo;
        } catch (IOException | GeneralSecurityException | RuntimeException unavailable) {
            // Logos are often gone; the channel is still there.
            return null;
        }
    }

    private static String name(String address) throws GeneralSecurityException {
        byte[] hash =
                MessageDigest.getInstance("SHA-256")
                        .digest(address.getBytes(StandardCharsets.UTF_8));
        return new BigInteger(1, hash).toString(16);
    }

    private InputStream open(String address) throws IOException {
        if (address.startsWith("content://")) {
            InputStream in = resolver.openInputStream(Uri.parse(address));
            if (in == null) throw new IOException();
            return in;
        }
        if (!online.getAsBoolean()) throw new IOException();
        return http.open(address, Map.of(), MOST_BYTES, new Task());
    }

    private void download(String address, File file) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException();
        File part = File.createTempFile("part", null, folder);
        try {
            try (InputStream in = open(address);
                    OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[1 << 14];
                long total = 0;
                for (int count; (count = in.read(buffer)) >= 0; ) {
                    out.write(buffer, 0, count);
                    if ((total += count) > MOST_BYTES * 4L) throw new IOException();
                }
            }
            if (!part.renameTo(file)) throw new IOException();
        } finally {
            part.delete();
        }
        trim(file.length());
    }

    /** Looks at the folder now and then only, because it can hold thousands of files. */
    private synchronized void trim(long added) {
        written -= added;
        if (written > 0) return;
        written = DISK / 8;
        File[] files = folder.listFiles();
        if (files == null) return;
        Map<File, Long> used = new HashMap<>();
        long total = 0;
        for (File file : files) {
            used.put(file, file.lastModified());
            total += file.length();
        }
        Arrays.sort(files, Comparator.comparing(used::get));
        for (int i = 0; total > DISK && i < files.length; i++) {
            total -= files[i].length();
            files[i].delete();
        }
    }

    private Bitmap decode(File file) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), options);
        long pixels = (long) options.outWidth * options.outHeight;
        if (options.outWidth <= 0 || options.outHeight <= 0 || pixels > MOST_PIXELS) return null;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= size)
            options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(file.getPath(), options);
    }
}
