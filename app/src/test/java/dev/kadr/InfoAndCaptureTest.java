package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.widget.TextView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;

import java.io.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class InfoAndCaptureTest {
    private final PlayerRig rig = new PlayerRig();

    @After
    public void close() {
        rig.close();
    }

    private void open(int row) {
        rig.click(R.string.more);
        rig.pick(row);
    }

    private void await(java.util.function.BooleanSupplier condition) {
        long until = System.nanoTime() + 20_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue("Too slow", System.nanoTime() < until);
            rig.pass(20);
            Thread.yield();
        }
    }

    @Test
    public void infoNamesContainerLengthAndTracks() {
        rig.app.library.add("content://test/a.mkv", "Film.mkv");
        rig.play("content://test/a.mkv");
        open(R.string.info);
        for (String text : new String[] {"Film.mkv", "Matroska", "01:00", "Audio 2", "Subtitles 1"})
            assertTrue(text, rig.shows(text));
    }

    @Test
    public void statisticsStayWhileTheControlsAreHidden() {
        rig.play("content://test/a.mkv");
        open(R.string.stats_show);
        rig.screen.tap();
        rig.pass(700);
        assertTrue(rig.shows("Data rate: 1 Mbit/s"));
        assertTrue(rig.shows("Frames: 10 shown, 0 dropped"));
        assertTrue(rig.shows("hardware if possible"));
        rig.app.settings.set(PicturePreferences.GAMMA, 150);
        rig.pass(700);
        assertTrue(rig.shows("Decoder: Software"));
        rig.screen.tap();
        open(R.string.stats_hide);
        rig.pass(700);
        assertFalse(rig.shows("Data rate: 1 Mbit/s"));
    }

    @Test
    public void screenshotsTellWhenThereIsNoPicture() {
        rig.play("content://test/a.mkv");
        open(R.string.screenshot);
        assertEquals(rig.text(R.string.picture_unreadable), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void screenshotIsSavedInFullSizeAndCanBeShared() throws IOException {
        rig.play("content://test/a.mkv");
        rig.engine.size = new PictureSize(192, 108);
        rig.engine.frame = Bitmap.createBitmap(192, 108, Bitmap.Config.ARGB_8888);
        Robolectric.buildContentProvider(Gallery.class).create("media");
        open(R.string.screenshot);
        AlertDialog menu = ShadowAlertDialog.getLatestAlertDialog();
        await(
                () ->
                        ShadowAlertDialog.getLatestAlertDialog() != menu
                                || ShadowToast.getTextOfLatestToast() != null);
        assertNull(ShadowToast.getTextOfLatestToast());
        AlertDialog saved = ShadowAlertDialog.getLatestAlertDialog();
        TextView message = saved.findViewById(android.R.id.message);
        assertEquals("Saved in Pictures/Kadr", message.getText().toString());
        saved.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        rig.pass(10);
        Intent chooser = shadowOf(rig.screen).getNextStartedActivity();
        while (chooser != null && !Intent.ACTION_CHOOSER.equals(chooser.getAction()))
            chooser = shadowOf(rig.screen).getNextStartedActivity();
        assertNotNull(chooser);
        Intent send = chooser.getParcelableExtra(Intent.EXTRA_INTENT);
        assertEquals("image/png", send.getType());
        Bitmap image = BitmapFactory.decodeFile(Gallery.file.getPath());
        assertEquals(192, image.getWidth());
        assertEquals(108, image.getHeight());
    }

    @Test
    @Config(sdk = 28)
    public void olderDevicesAskForPermission() {
        rig.play("content://test/a.mkv");
        open(R.string.screenshot);
        String[] asked = shadowOf(rig.screen).getLastRequestedPermission().requestedPermissions;
        assertArrayEquals(new String[] {Manifest.permission.WRITE_EXTERNAL_STORAGE}, asked);
        rig.screen.onRequestPermissionsResult(CaptureMenu.PERMISSION, asked, new int[] {-1});
        assertEquals(rig.text(R.string.storage_needed), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void clipsAreOfferedBetweenAAndB() {
        rig.play("content://test/a.mkv");
        rig.click(R.string.more);
        assertFalse(rows().contains("Save section"));
        rig.service.session.policy().loopPoint(1000);
        rig.service.session.policy().loopPoint(5000);
        rig.click(R.string.more);
        assertTrue(rows().contains("Save section"));
    }

    private static String rows() {
        var list = ShadowAlertDialog.getLatestAlertDialog().getListView().getAdapter();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < list.getCount(); i++) all.append(list.getItem(i)).append('\n');
        return all.toString();
    }

    /** Stands in for Android's MediaStore. */
    public static final class Gallery extends ContentProvider {
        static File file;

        @Override
        public boolean onCreate() {
            file = new File(getContext().getCacheDir(), "saved");
            return true;
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            assertEquals("Pictures/Kadr", values.getAsString("relative_path"));
            return Uri.withAppendedPath(uri, "1");
        }

        @Override
        public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
            return ParcelFileDescriptor.open(
                    file,
                    ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE);
        }

        @Override
        public int update(Uri uri, ContentValues values, String where, String[] args) {
            return 1;
        }

        @Override
        public int delete(Uri uri, String where, String[] args) {
            return 1;
        }

        @Override
        public Cursor query(Uri u, String[] c, String w, String[] a, String o) {
            return null;
        }

        @Override
        public String getType(Uri uri) {
            return null;
        }
    }
}
