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
        for (String label :
                List.of(
                        "Субтитры",
                        "Звук",
                        "Скорость",
                        "Блокировка",
                        "Вперёд на 10 секунд",
                        "Пауза",
                        "Ещё",
                        "Очередь",
                        "Масштаб",
                        "Картинка в картинке")) {
            ArrayList<View> views = new ArrayList<>();
            decor.findViewsWithText(views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertFalse(label, views.isEmpty());
            if (label.equals("Блокировка")) {
                views.get(0).performClick();
                views.clear();
                decor.findViewsWithText(
                        views, "Разблокировать", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
                assertEquals(1, views.size());
                views.get(0).performClick();
            }
        }
    }
}
