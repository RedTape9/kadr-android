package dev.kadr;

import static org.junit.Assert.*;

import android.content.*;
import android.net.Uri;
import android.os.SystemClock;

import androidx.core.content.FileProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.io.*;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class DecodeTest {
    @Test
    public void h264Mp4() throws Exception {
        decode("mp4");
    }

    @Test
    public void hevcMkv() throws Exception {
        decode("mkv");
    }

    @Test
    public void mpeg4Avi() throws Exception {
        decode("avi");
    }

    @Test
    public void vp9Webm() throws Exception {
        decode("webm");
    }

    @Test
    public void h264Mov() throws Exception {
        decode("mov");
    }

    @Test
    public void mpeg2ProgramStream() throws Exception {
        decode("mpg");
    }

    @Test
    public void h264TransportStream() throws Exception {
        decode("ts");
    }

    @Test
    public void flashVideo() throws Exception {
        decode("flv");
    }

    @Test
    public void windowsMedia() throws Exception {
        decode("wmv");
    }

    @Test
    public void threeGp() throws Exception {
        decode("3gp");
    }

    private void decode(String ext) throws Exception {
        var test = InstrumentationRegistry.getInstrumentation();
        Context context = test.getTargetContext();
        File dir = new File(context.getCacheDir(), "fixtures");
        dir.mkdirs();
        File file = new File(dir, "clip." + ext);
        try (InputStream in = test.getContext().getAssets().open(file.getName());
                FileOutputStream out = new FileOutputStream(file)) {
            byte[] data = new byte[8192];
            for (int n; (n = in.read(data)) != -1; ) out.write(data, 0, n);
        }
        Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fixtures", file);
        Intent open =
                new Intent(context, PlayerActivity.class)
                        .setData(uri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PlayerActivity activity = (PlayerActivity) test.startActivitySync(open);
        try {
            AtomicInteger decoded = new AtomicInteger();
            long until = SystemClock.elapsedRealtime() + 30000;
            do {
                SystemClock.sleep(300);
                test.runOnMainSync(
                        () -> {
                            if (!activity.ready()) return;
                            var media = activity.service.engine.player.getMedia();
                            if (media == null) return;
                            try {
                                var stats = media.getStats();
                                if (stats != null) decoded.set(stats.decodedVideo);
                            } finally {
                                media.release();
                            }
                        });
            } while (decoded.get() < 2 && SystemClock.elapsedRealtime() < until);
            assertTrue("No video decoded for " + ext, decoded.get() >= 2);
        } finally {
            test.runOnMainSync(activity::finish);
            test.waitForIdleSync();
        }
    }
}
