package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.SurfaceTexture;
import android.os.Looper;
import android.view.*;
import android.widget.FrameLayout;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.*;

/** LibVLC crashes if the surface for subtitles appears twice, too early or after its release. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class TextureSurfaceTest {
    private final Activity screen = Robolectric.buildActivity(Activity.class).setup().get();
    private final TextureSurface subtitles = new TextureSurface(screen);
    private final List<String> events = new ArrayList<>();
    private boolean videoReady;
    private final TextureView video =
            new TextureView(screen) {
                @Override
                public boolean isAvailable() {
                    return videoReady;
                }
            };
    private final SurfaceHolder.Callback listener =
            new SurfaceHolder.Callback() {
                public void surfaceCreated(SurfaceHolder holder) {
                    assertTrue(holder.getSurface().isValid());
                    events.add("created");
                }

                public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {}

                public void surfaceDestroyed(SurfaceHolder holder) {
                    events.add("destroyed");
                }
            };

    @Before
    public void show() {
        FrameLayout frame = new FrameLayout(screen);
        frame.addView(video);
        subtitles.getHolder().addCallback(listener);
        assertFalse("nothing before the announcement", subtitles.getHolder().getSurface().isValid());
        subtitles.above(video);
        assertSame(frame, subtitles.view.getParent());
    }

    private void available() {
        subtitles.view
                .getSurfaceTextureListener()
                .onSurfaceTextureAvailable(new SurfaceTexture(0), 10, 10);
        pass();
    }

    private static void pass() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    }

    @Test
    public void waitsForTheVideo() {
        available();
        assertEquals(List.of(), events);
        videoReady = true;
        pass();
        assertEquals(List.of("created"), events);
        pass();
        assertEquals("only once", 1, events.size());
    }

    @Test
    public void tellsWhenItIsGone() {
        videoReady = true;
        available();
        subtitles.view.getSurfaceTextureListener().onSurfaceTextureDestroyed(null);
        assertEquals(List.of("created", "destroyed"), events);
        assertFalse(subtitles.getHolder().getSurface().isValid());
    }

    @Test
    public void staysSilentAfterTheRelease() {
        available();
        subtitles.getHolder().removeCallback(listener);
        videoReady = true;
        pass();
        subtitles.view.getSurfaceTextureListener().onSurfaceTextureDestroyed(null);
        assertEquals(List.of(), events);
    }
}
