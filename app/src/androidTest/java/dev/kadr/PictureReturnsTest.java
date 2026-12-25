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
        if (player != null) test.runOnMainSync(player::finish);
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
    public void afterPictureInPictureWhileTurned() {
        look(TURNED);
        afterPictureInPicture();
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

    private static final Look TURNED = new Look(90, true, 20, 10, -30, 0);

    private void look(Look look) {
        test.runOnMainSync(() -> player.service.engine.look(look));
    }

    /** Attaches anew, because the way of drawing only changes back then. */
    private void attach() {
        test.runOnMainSync(
                () -> player.service.engine.attach((android.view.ViewGroup) player.videoArea()));
    }

    @Test
    public void afterSwitchingQuickly() {
        // At once, within a frame and after some frames.
        for (int pause : new int[] {0, 0, 5, 20, 60, 200}) {
            look(TURNED);
            SystemClock.sleep(pause);
            look(Look.PLAIN);
            attach();
            SystemClock.sleep(pause);
        }
        look(TURNED);
        assertPicture("after switching to turned");
        look(Look.PLAIN);
        attach();
        assertPicture("after switching back");
    }

    @Test
    public void withSubtitlesWhileTurned() {
        test.runOnMainSync(
                () -> {
                    var engine = player.service.engine;
                    var tracks = engine.tracks(Track.Kind.SUBTITLE);
                    assertFalse(tracks.isEmpty());
                    engine.select(Track.Kind.SUBTITLE, tracks.get(0).id());
                });
        look(TURNED);
        assertPicture("with subtitles");
        SystemClock.sleep(1500);
        assertPicture("still with subtitles");
    }

    @Test
    public void whenTheScreenRotatesWhileTurned() {
        look(TURNED);
        for (int orientation :
                new int[] {
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }) {
            test.runOnMainSync(() -> player.setRequestedOrientation(orientation));
            SystemClock.sleep(300);
        }
        assertPicture("after rotating");
    }

    @Test
    public void closingWhileSwitchingDoesNotCrash() {
        test.runOnMainSync(
                () -> {
                    player.service.engine.look(TURNED);
                    player.finish();
                });
        SystemClock.sleep(1500);
        test.waitForIdleSync();
        assertTrue(player.isFinishing());
    }
}
