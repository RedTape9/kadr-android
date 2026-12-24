package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.View;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

/** The app is used before the saved library has been read. */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = 34,
        qualifiers = "w360dp-h720dp",
        instrumentedPackages = "org.videolan.libvlc",
        shadows = {FakeVlc.Core.class, FakeVlc.Player.class})
public class EarlyStartTest {
    private static final String FILM = "https://example.org/film.mkv";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private final Deque<Runnable> disk = new ArrayDeque<>();

    @Before
    public void saveFilmAndRestart() {
        Startup.finish(app);
        restart();
        finishDisk();
        app.library.add(FILM, "Film");
        app.library.progress(FILM, 16000, 60000);
        app.library.add("content://test/other", "Other");
        app.playlists.add("X", FILM);
        finishDisk();
        restart();
        assertFalse(app.library.ready());
    }

    private void restart() {
        app.open(disk::add);
    }

    private void finishDisk() {
        while (!disk.isEmpty()) {
            disk.remove().run();
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private static List<View> views(Activity screen, String label) {
        ArrayList<View> views = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(
                        views,
                        label,
                        View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return views;
    }

    private static boolean shows(Activity screen, String label) {
        shadowOf(Looper.getMainLooper()).idle();
        return views(screen, label).stream().anyMatch(View::isShown);
    }

    @Test
    public void emptyLibraryIsOnlyAnnouncedOnceKnown() {
        app.library = new Library(new Storage(app, disk::add));
        LibraryActivity screen = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        assertFalse(shows(screen, app.getString(R.string.library_title)));
        app.library.load(List.of());
        assertTrue(shows(screen, app.getString(R.string.library_title)));
    }

    @Test
    public void savedVideosAppearAfterLoading() {
        LibraryActivity screen = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        assertFalse(shows(screen, "Other"));
        assertFalse(shows(screen, app.getString(R.string.library_title)));
        finishDisk();
        assertTrue(shows(screen, "Other"));
        assertFalse(shows(screen, app.getString(R.string.library_title)));
    }

    @Test
    public void playlistsOpenAfterLoading() {
        LibraryActivity screen = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        views(screen, app.getString(R.string.playlists)).get(0).performClick();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
        finishDisk();
        assertEquals(
                "X", ShadowAlertDialog.getLatestAlertDialog().getListView().getItemAtPosition(0));
    }

    @Test
    public void closedScreenDoesNotOpenPlaylists() {
        ActivityController<LibraryActivity> screen =
                Robolectric.buildActivity(LibraryActivity.class).setup();
        views(screen.get(), app.getString(R.string.playlists)).get(0).performClick();
        screen.pause().stop().destroy();
        finishDisk();
        assertNull(ShadowAlertDialog.getLatestAlertDialog());
    }

    @Test
    public void viewIntentKeepsSavedVideosAndIsSavedItself() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("content://test/new.mkv"));
        LibraryActivity screen =
                Robolectric.buildActivity(LibraryActivity.class, intent).setup().get();
        assertEquals(intent.getData(), shadowOf(screen).getNextStartedActivity().getData());
        finishDisk();
        restart();
        finishDisk();
        assertEquals(
                List.of("content://test/new.mkv", "content://test/other", FILM),
                app.library.list("", false).stream().map(Video::uri).toList());
        assertEquals(16000, app.library.get(FILM).position());
    }

    private ActivityController<PlayerActivity> openPlayer(PlaybackService service) {
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        Intent intent = new Intent(app, PlayerActivity.class).setData(Uri.parse(FILM));
        ActivityController<PlayerActivity> player =
                Robolectric.buildActivity(PlayerActivity.class, intent).setup();
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(10));
        assertNotNull(player.get().service);
        return player;
    }

    @Test
    public void playerWaitsForTheSavedPosition() {
        PlaybackService service = Robolectric.setupService(PlaybackService.class);
        ActivityController<PlayerActivity> player = openPlayer(service);
        assertNull(service.session.current());
        finishDisk();
        assertEquals(FILM, service.session.current());
        assertEquals("Film", service.current().title());
        assertEquals(16000, app.library.get(FILM).position());
        player.pause().stop().destroy();
        finishDisk();
        assertEquals(16000, app.library.get(FILM).position());
    }

    @Test
    public void playerLeftWhileLoadingStartsOnlyWhenItReturns() {
        PlaybackService service = Robolectric.setupService(PlaybackService.class);
        ActivityController<PlayerActivity> player = openPlayer(service);
        player.pause().stop();
        finishDisk();
        assertNull(service.session.current());
        player.restart().start().resume();
        assertEquals(FILM, service.session.current());
    }

    @Test
    public void notificationCommandAfterProcessRestartChangesNothing() {
        for (String action : List.of("toggle", "next", "stop"))
            Robolectric.buildService(
                            PlaybackService.class,
                            new Intent(app, PlaybackService.class).setAction(action))
                    .create()
                    .startCommand(0, 1)
                    .destroy();
        finishDisk();
        assertEquals(16000, app.library.get(FILM).position());
    }
}
