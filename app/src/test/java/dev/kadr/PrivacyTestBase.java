package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.*;

import org.robolectric.*;

import java.io.*;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import java.util.function.BooleanSupplier;

/** An app with a readable video and a private area that needs no Android Keystore. */
abstract class PrivacyTestBase {
    static final String FILM = "content://films/document/film.mkv";
    final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    final MemorySecrets secrets = new MemorySecrets();
    Films films;

    void prepare() {
        Startup.finish(app);
        app.privacy = new Privacy(app, secrets);
        app.privacy.load();
        films = Robolectric.setupContentProvider(Films.class, "films");
        app.library.add(FILM, "Secret film.mkv");
    }

    void await(BooleanSupplier condition) {
        long until = System.nanoTime() + 30_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue("Too slow", System.nanoTime() < until);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20));
            Thread.yield();
        }
    }

    Privacy.Result seal() {
        Privacy.Result[] result = new Privacy.Result[1];
        app.privacy.seal(FILM, "Secret film.mkv", percent -> {}, r -> result[0] = r);
        await(() -> result[0] != null);
        return result[0];
    }

    Privacy.Result hide() {
        Privacy.Result[] result = new Privacy.Result[1];
        app.privacy.hide(FILM, "Secret film.mkv", r -> result[0] = r);
        await(() -> result[0] != null);
        return result[0];
    }

    /** Hands out one file and lets it be deleted. */
    public static final class Films extends ContentProvider {
        static final byte[] DATA = new byte[200_000];

        static {
            new Random(4).nextBytes(DATA);
        }

        File file;
        boolean deleted, protectedFile, broken;

        @Override
        public boolean onCreate() {
            file = new File(getContext().getCacheDir(), "film");
            try {
                Files.write(file.toPath(), DATA);
            } catch (IOException failed) {
                throw new AssertionError(failed);
            }
            return true;
        }

        @Override
        public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            if (broken) throw new FileNotFoundException();
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override
        public Bundle call(String method, String arg, Bundle extras) {
            if (protectedFile) throw new SecurityException();
            if (method.equals("android:deleteDocument")) deleted = true;
            return new Bundle();
        }

        @Override
        public Cursor query(Uri u, String[] c, String w, String[] a, String o) {
            MatrixCursor result = new MatrixCursor(new String[] {"_display_name"});
            result.addRow(new Object[] {"Secret film.mkv"});
            return result;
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
}
