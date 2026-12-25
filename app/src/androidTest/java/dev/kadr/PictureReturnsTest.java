package dev.kadr;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.accessibilityservice.AccessibilityService;
import android.app.Instrumentation;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.*;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicReference;

/** The picture is there again after everything that takes it away for a moment. */
@RunWith(AndroidJUnit4.class)
public class PictureReturnsTest {
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Context context = test.getTargetContext();
    private PlayerActivity player;

    @Before
    public void play() throws Exception {
        player =
                (PlayerActivity)
                        test.startActivitySync(
                                new Intent(context, PlayerActivity.class)
                                        .setData(Fixtures.open("tracks.mkv"))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        assertPicture("before");
    }

    @After
    public void close() {
        test.runOnMainSync(player::finish);
        test.waitForIdleSync();
    }

    private void assertPicture(String when) {
        long until = SystemClock.elapsedRealtime() + 30_000;
        while (!bright()) {
            assertTrue("No picture " + when, SystemClock.elapsedRealtime() < until);
            SystemClock.sleep(300);
        }
    }

    private boolean bright() {
        AtomicReference<Bitmap> frame = new AtomicReference<>();
        test.runOnMainSync(
                () -> {
                    if (!player.ready()) return;
                    if (player.service.session.ended()) player.service.toggle();
                    player.service.engine.capture(64, 36, frame::set);
                });
        SystemClock.sleep(200);
        Bitmap image = frame.get();
        if (image == null) return false;
        for (int x = 4; x < 64; x += 8)
            for (int y = 4; y < 36; y += 8) if ((image.getPixel(x, y) & 0xf0f0f0) != 0) return true;
        return false;
    }

    @Test
    public void afterPictureInPicture() {
        assumeTrue(
                context.getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE));
        test.getUiAutomation()
                .performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        long until = SystemClock.elapsedRealtime() + 10_000;
        while (!player.isInPictureInPictureMode() && SystemClock.elapsedRealtime() < until)
            SystemClock.sleep(200);
        assertTrue("small window", player.isInPictureInPictureMode());
        context.startActivity(
                new Intent(context, PlayerActivity.class)
                        .setAction("resume")
                        .setData(player.getIntent().getData())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until = SystemClock.elapsedRealtime() + 10_000;
        while (player.isInPictureInPictureMode() && SystemClock.elapsedRealtime() < until)
            SystemClock.sleep(200);
        assertPicture("after the small window");
    }

    @Test
    public void whileTurnedAndColoured() {
        test.runOnMainSync(
                () -> player.service.engine.look(new Look(90, true, 20, 10, -30, 0)));
        assertPicture("while turned");
    }

    @Test
    public void withGamma() {
        test.runOnMainSync(() -> player.app().settings.set(PicturePreferences.GAMMA, 150));
        try {
            assertPicture("with gamma");
        } finally {
            test.runOnMainSync(() -> player.app().settings.reset(PicturePreferences.GAMMA));
        }
    }
}
