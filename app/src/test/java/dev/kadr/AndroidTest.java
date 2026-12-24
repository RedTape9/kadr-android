package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.View;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AndroidTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test
    public void reloadsNamesAndLongBookmarksWithoutLoss() {
        var list =
                List.of(
                        new Video(
                                "content://a/1",
                                "Море \"🌊\"",
                                4200,
                                5000000000L,
                                true,
                                List.of(7L, 4000000000L)));
        new VideoStore(context).save(list);
        assertEquals(list, new VideoStore(context).read());
    }

    @Test
    public void viewIntentOpensContentInInternalPlayer() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("content://test/film.mkv"));
        LibraryActivity library =
                Robolectric.buildActivity(LibraryActivity.class, intent).setup().get();
        Intent video = shadowOf(library).getNextStartedActivity();
        assertNotNull(video);
        assertEquals("dev.kadr.PlayerActivity", video.getComponent().getClassName());
        assertEquals(intent.getData(), video.getData());
    }

    @Test
    public void playerIsPrivateAndSupportsPip() throws Exception {
        var pm = context.getPackageManager();
        var info =
                pm.getPackageInfo(
                        context.getPackageName(), android.content.pm.PackageManager.GET_ACTIVITIES);
        var player =
                Arrays.stream(info.activities)
                        .filter(a -> a.name.endsWith(".PlayerActivity"))
                        .findFirst();
        assertTrue(player.isPresent());
        assertFalse(player.get().exported);
        assertTrue((player.get().flags & 0x400000) != 0);
    }

    @Test
    public void playerOffersTrackControlsAndScreenLock() throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("dev.kadr.PlayerActivity");
        } catch (ClassNotFoundException ignored) {
        }
        assertNotNull(type);
        Intent intent = new Intent().setData(Uri.parse("content://test/clip.mp4"));
        Activity player =
                Robolectric.buildActivity(type.asSubclass(Activity.class), intent).setup().get();
        var decor = player.getWindow().getDecorView();
        for (int id :
                List.of(
                        R.string.subtitles,
                        R.string.audio,
                        R.string.speed,
                        R.string.lock,
                        R.string.pause,
                        R.string.more,
                        R.string.queue,
                        R.string.scale,
                        R.string.picture_in_picture)) {
            String label = context.getString(id);
            ArrayList<View> views = new ArrayList<>();
            decor.findViewsWithText(views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertFalse(label, views.isEmpty());
            if (id == R.string.lock) {
                views.get(0).performClick();
                views.clear();
                decor.findViewsWithText(
                        views,
                        context.getString(R.string.unlock),
                        View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                assertEquals(1, views.size());
                views.get(0).performClick();
            }
        }
        for (int skip : List.of(R.plurals.skip_back, R.plurals.skip_forward)) {
            String label = context.getResources().getQuantityString(skip, 10, 10);
            ArrayList<View> views = new ArrayList<>();
            decor.findViewsWithText(views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertEquals(label, 1, views.size());
        }
    }

    @Test
    @Config(qualifiers = "ru")
    public void untitledVideoIsStoredWithoutText() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("content://test"));
        LibraryActivity library =
                Robolectric.buildActivity(LibraryActivity.class, intent).setup().get();
        assertEquals("", library.app().library.get("content://test").title());
        assertEquals("", new VideoStore(context).read().get(0).title());
    }
}
