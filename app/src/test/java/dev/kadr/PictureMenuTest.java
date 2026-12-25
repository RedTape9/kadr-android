package dev.kadr;

import static org.junit.Assert.*;

import android.app.AlertDialog;
import android.graphics.*;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w800dp-h360dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PictureMenuTest {
    private final PlayerRig rig = new PlayerRig();

    @Before
    public void play() {
        rig.play("content://test/film.mkv");
    }

    @After
    public void close() {
        rig.close();
    }

    private void open(int row) {
        rig.click(R.string.scale);
        rig.pick(row);
    }

    private void frame(int bars) {
        rig.engine.frame = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(rig.engine.frame);
        canvas.drawColor(Color.BLACK);
        Paint paint = new Paint();
        paint.setColor(0xff808080);
        canvas.drawRect(0, bars, 320, 180 - bars, paint);
    }

    @Test
    public void offersToCutOffBlackBars() {
        frame(20);
        open(R.string.bars_remove);
        rig.pass(1000);
        AlertDialog offer = ShadowAlertDialog.getLatestAlertDialog();
        offer.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        rig.pass(10);
        assertEquals("the width is the limit", 800 / 640f, rig.engine.zoom().factor(), .03);
    }

    @Test
    public void saysWhenThereIsNothingToCutOff() {
        frame(0);
        open(R.string.bars_remove);
        rig.pass(1000);
        assertEquals("No black bars found", ShadowToast.getTextOfLatestToast());
        rig.engine.frame = null;
        open(R.string.bars_remove);
        rig.pass(1000);
        assertEquals(rig.text(R.string.picture_unreadable), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void turnsAndMirrorsAtOnceButReloadsForDeinterlacing() {
        open(R.string.picture_adjust);
        rig.click(R.string.picture_turn);
        rig.click(R.string.picture_mirror);
        assertEquals(new Look(90, true, 0, 0, 0, 0), rig.engine.look());
        assertEquals(1, rig.engine.loaded.size());
        rig.click(R.string.deinterlace);
        rig.pick("Yadif");
        assertEquals(2, rig.engine.loaded.size());
        assertEquals(MediaOptions.Deinterlace.YADIF, rig.engine.options.deinterlace());
        rig.click(R.string.reset);
        assertEquals(Look.PLAIN, rig.engine.look());
        assertEquals(MediaOptions.Deinterlace.AUTO, rig.engine.options.deinterlace());
    }

    @Test
    public void picturesAreTurnedAndStretchedAroundTheirCentre() {
        View video = new View(rig.screen);
        PictureView picture = new PictureView(rig.screen, video);
        FrameLayout parent = new FrameLayout(rig.screen);
        parent.addView(picture);
        picture.show(90, 1, new Zoom(2, .1f, 0), new PictureSize(1600, 900));
        int exactly = View.MeasureSpec.EXACTLY;
        parent.measure(
                View.MeasureSpec.makeMeasureSpec(800, exactly),
                View.MeasureSpec.makeMeasureSpec(400, exactly));
        parent.layout(0, 0, 800, 400);
        assertEquals(400, video.getWidth());
        assertEquals(800, video.getHeight());
        assertEquals(200, video.getLeft());
        assertEquals(90, video.getRotation(), 0);
        assertEquals(80, video.getTranslationX(), 0);
        // A square is as wide as the video but higher.
        assertEquals(2, video.getScaleX(), .01);
        assertEquals(2 * 16 / 9f, video.getScaleY(), .01);
    }
}
