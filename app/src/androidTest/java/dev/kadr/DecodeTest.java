package dev.kadr;

import static org.junit.Assert.*;

import android.content.*;
import android.net.Uri;
import android.os.IBinder;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(AndroidJUnit4.class)
public class DecodeTest {
    @Test
    public void h264Mp4() throws Exception {
        decode("mp4");
    }

    @Test
    public void hevcMkv() throws Exception {
        // The emulator's own HEVC decoder crashes the whole emulator now and then.
        if (android.os.Build.HARDWARE.matches("ranchu|goldfish")) withSoftwareDecoder("mkv");
        else decode("mkv");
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

    private void withSoftwareDecoder(String ext) throws Exception {
        var test = InstrumentationRegistry.getInstrumentation();
        Context context = test.getTargetContext();
        var bound = new CompletableFuture<PlaybackService>();
        ServiceConnection connection =
                new ServiceConnection() {
                    public void onServiceConnected(ComponentName name, IBinder binder) {
                        bound.complete(((PlaybackService.Connection) binder).service());
                    }

                    public void onServiceDisconnected(ComponentName name) {}
                };
        assertTrue(
                context.bindService(
                        new Intent(context, PlaybackService.class),
                        connection,
                        Context.BIND_AUTO_CREATE));
        try {
            PlaybackService service = bound.get(10, TimeUnit.SECONDS);
            test.runOnMainSync(() -> service.options = service.options.withHardware(false));
            decode(ext);
        } finally {
            context.unbindService(connection);
        }
    }

    private void decode(String ext) throws Exception {
        var test = InstrumentationRegistry.getInstrumentation();
        Context context = test.getTargetContext();
        Uri uri = Fixtures.open("clip." + ext);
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
                            activity.service
                                    .engine
                                    .statistics()
                                    .ifPresent(s -> decoded.set(s.decodedVideo()));
                        });
            } while (decoded.get() < 2 && SystemClock.elapsedRealtime() < until);
            assertTrue("No video decoded for " + ext, decoded.get() >= 2);
        } finally {
            test.runOnMainSync(activity::finish);
            test.waitForIdleSync();
        }
    }
}
