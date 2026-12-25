package dev.kadr;

import static org.junit.Assert.*;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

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

    /** Before Android 10 the user is asked; the app itself does that before saving. */
    private void allowStorage() throws IOException {
        if (Build.VERSION.SDK_INT >= 29) return;
        String command =
                "pm grant " + context.getPackageName() + " android.permission.WRITE_EXTERNAL_STORAGE";
        try (InputStream done =
                new ParcelFileDescriptor.AutoCloseInputStream(
                        InstrumentationRegistry.getInstrumentation()
                                .getUiAutomation()
                                .executeShellCommand(command))) {
            while (done.read() >= 0) {}
        }
        assertTrue(GalleryFiles.allowed(context));
        // Android opens the storage for the app a little later.
        File storage = Environment.getExternalStorageDirectory();
        for (int i = 0; i < 100 && !storage.canWrite(); i++) SystemClock.sleep(100);
        StringBuilder mounts = new StringBuilder(storage + "\n");
        try (BufferedReader in = new BufferedReader(new FileReader("/proc/self/mountinfo"))) {
            for (String line; (line = in.readLine()) != null; )
                if (line.contains("storage") || line.contains("runtime")) mounts.append(line).append('\n');
        }
        assertTrue(mounts.toString(), storage.canWrite());
    }

    @Test
    public void savesIntoTheGallery() throws Exception {
        allowStorage();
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
