package dev.kadr;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.*;

@RunWith(AndroidJUnit4.class)
public class ClipExporterTest {
    private final Context context = Fixtures.context();

    @Test
    public void clipIsPlayableAndHasTheRightLength() throws Exception {
        File target = new File(context.getCacheDir(), "clip-export.mp4");
        try (ClipExporter exporter = new ClipExporter(context, Fixtures.open("tracks.mkv"));
                RandomAccessFile file = new RandomAccessFile(target, "rw")) {
            assertEquals(ClipFormat.Container.MP4, exporter.format().container());
            assertFalse(exporter.format().silent());
            exporter.write(file.getFD(), 3000, 6000);
        }
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(target.getPath());
            long length =
                    Long.parseLong(
                            reader.extractMetadata(
                                    MediaMetadataRetriever.METADATA_KEY_DURATION));
            assertTrue("Length " + length, length >= 2500 && length <= 6500);
            assertNotNull(reader.getFrameAtTime(0));
        } finally {
            reader.release();
            assertTrue(target.delete());
        }
    }

    /**
     * Before Android 10 the user is asked. Granting it from here does not open the storage for a
     * process that is already running, so the app has to be installed with -PgrantAll.
     */
    private void needsStorage() {
        assumeTrue(
                "Only with permission",
                Build.VERSION.SDK_INT >= 29
                        || Environment.getExternalStorageDirectory().canWrite());
        assertTrue(GalleryFiles.allowed(context));
    }

    @Test
    public void savesIntoTheGallery() throws Exception {
        needsStorage();
        Uri saved =
                GalleryFiles.save(
                        context,
                        "kadr-test.png",
                        "image/png",
                        file -> {
                            try (OutputStream out =
                                    new FileOutputStream(file.getFileDescriptor())) {
                                out.write(new byte[] {1, 2, 3});
                            }
                        });
        try (InputStream in = context.getContentResolver().openInputStream(saved)) {
            assertEquals(1, in.read());
        } finally {
            context.getContentResolver().delete(saved, null, null);
        }
    }
}
