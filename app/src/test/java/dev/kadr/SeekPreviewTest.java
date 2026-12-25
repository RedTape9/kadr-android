package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.os.*;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;

import java.util.*;
import java.util.function.Consumer;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w640dp-h360dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SeekPreviewTest {
    private final PlayerRig rig = new PlayerRig();
    private final List<Long> read = Collections.synchronizedList(new ArrayList<>());
    private boolean readable = true;

    private final class Reader extends PreviewReader {
        Reader() {
            super(rig.app);
        }

        @Override
        Bitmap frame(String uri, long time, int width, int height, MediaOptions options) {
            assertNotSame("not on the main thread", Looper.getMainLooper(), Looper.myLooper());
            read.add(time);
            if (!readable) return null;
            Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
            image.eraseColor(0xff4060a0);
            return image;
        }
    }

    @After
    public void close() {
        rig.close();
    }

    private SeekBar play(String uri) {
        rig.play(uri);
        rig.screen.preview.reader(new Reader());
        rig.pass(400);
        return (SeekBar) rig.view(R.string.position);
    }

    private void touch(SeekBar bar, int action, float share) {
        float x =
                bar.getPaddingLeft()
                        + share * (bar.getWidth() - bar.getPaddingLeft() - bar.getPaddingRight());
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, 20, 0);
        bar.dispatchTouchEvent(event);
        event.recycle();
    }

    private void settle(int pictures) {
        long until = System.nanoTime() + 20_000_000_000L;
        while (read.size() < pictures) {
            assertTrue("Too slow", System.nanoTime() < until);
            Thread.yield();
        }
        for (int i = 0; i < 20; i++) {
            shadowOf(Looper.getMainLooper()).idle();
            try {
                Thread.sleep(5);
            } catch (InterruptedException stop) {
                throw new AssertionError(stop);
            }
        }
    }

    private ImageView picture() {
        return (ImageView)
                ((ViewGroup) rig.views("00:45").stream()
                                .filter(v -> v.getParent() instanceof LinearLayout box
                                        && box.getChildAt(0) instanceof ImageView)
                                .findFirst().orElseThrow().getParent())
                        .getChildAt(0);
    }

    @Test
    public void sceneTimeAndChapterFollowTheFinger() throws Exception {
        SeekBar bar = play("content://test/a.mkv");
        touch(bar, MotionEvent.ACTION_DOWN, .1f);
        touch(bar, MotionEvent.ACTION_MOVE, .5f);
        touch(bar, MotionEvent.ACTION_MOVE, .75f);
        settle(1);
        assertTrue(picture().isShown());
        assertNotNull(picture().getDrawable());
        assertTrue(rig.shows("Chapter 2"));
        ScreenCheck.layout(rig.screen, 640, 360, "preview-640");
        View box = (View) picture().getParent();
        assertTrue(box.getTranslationX() > 300);
        assertTrue(box.getTranslationX() + box.getWidth() <= 640);
        ScreenCheck.layout(rig.screen, 320, 568, "preview-320");
        int before = read.size();
        touch(bar, MotionEvent.ACTION_MOVE, .75f);
        settle(before);
        assertEquals("taken from the cache", before, read.size());
        touch(bar, MotionEvent.ACTION_UP, .75f);
        assertFalse(rig.screen.preview.shown());
        assertEquals(45_000, rig.engine.time, 700);
    }

    @Test
    public void streamsShowOnlyTheTime() {
        SeekBar bar = play("rtsp://a.example/film");
        touch(bar, MotionEvent.ACTION_DOWN, .75f);
        settle(0);
        assertTrue(rig.screen.preview.shown());
        assertFalse(picture().isShown());
        assertTrue(read.isEmpty());
        touch(bar, MotionEvent.ACTION_UP, .75f);
    }

    @Test
    public void unreadableVideosAreTriedOnce() {
        readable = false;
        SeekBar bar = play("content://test/a.mkv");
        touch(bar, MotionEvent.ACTION_DOWN, .75f);
        settle(1);
        assertFalse(picture().isShown());
        touch(bar, MotionEvent.ACTION_MOVE, .2f);
        touch(bar, MotionEvent.ACTION_MOVE, .75f);
        settle(1);
        assertEquals(1, read.size());
        touch(bar, MotionEvent.ACTION_UP, .75f);
    }

    @Test
    public void arrowKeysOnTheTimelineSeek() {
        SeekBar bar = play("content://test/a.mkv");
        bar.setKeyProgressIncrement(1000);
        bar.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, new KeyEvent(0, KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(rig.engine.time > 5000);
        assertFalse(rig.screen.preview.shown());
    }
}
