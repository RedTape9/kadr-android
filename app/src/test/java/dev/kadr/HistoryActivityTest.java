package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp")
public class HistoryActivityTest {
    private static final String FILM = "content://test/a", EPISODE = "content://test/b";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private final FakeWeb web = new FakeWeb();

    @Before
    public void prepare() {
        restart();
        app.library.add(FILM, "The Matrix (1999).mkv");
        app.library.add(EPISODE, "Dark (2017) S01E02.mkv");
    }

    private void restart() {
        Startup.finish(app);
        app.open(Runnable::run);
        Startup.finish(app);
        Views.idle();
        app.web = web;
    }

    private HistoryActivity screen() {
        return Robolectric.buildActivity(HistoryActivity.class).setup().visible().get();
    }

    @Test
    public void entriesSurviveARestartAndCanBeRemoved() {
        app.library.progress(FILM, 50_000, 100_000);
        app.library.progress(EPISODE, 100_000, 100_000);
        restart();
        assertEquals(2, app.history.entries().size());
        HistoryActivity screen = screen();
        View root = screen.getWindow().getDecorView();
        assertTrue(Views.shows(root, Texts.date(screen, System.currentTimeMillis())));
        String remove = screen.getString(R.string.history_remove) + ": The Matrix (1999).mkv";
        Views.row(root, remove).performClick();
        assertEquals(List.of(EPISODE), app.history.entries().stream().map(History.Entry::name).toList());
        Views.row(root, screen.getString(R.string.history_clear)).performClick();
        Views.press(AlertDialog.BUTTON_POSITIVE);
        restart();
        assertEquals(0, app.history.entries().size());
        assertEquals("Positions stay", 50_000, app.library.get(FILM).position());
    }

    @Test
    public void incognitoOpensForeignVideosWithoutATrace() {
        app.settings.set(HistoryPreferences.INCOGNITO, true);
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("content://other/secret.mkv"));
        Robolectric.buildActivity(OpenActivity.class, intent).create();
        assertNotNull(app.library.get("content://other/secret.mkv"));
        app.library.progress("content://other/secret.mkv", 5000, 100_000);
        app.library.progress(FILM, 5000, 100_000);
        assertEquals(0, app.getContentResolver().getPersistedUriPermissions().size());
        assertEquals(0, app.history.entries().size());
        LibraryActivity library = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        Views.row(library.getWindow().getDecorView(), library.getString(R.string.incognito_on)).performClick();
        assertFalse(app.settings.get(HistoryPreferences.INCOGNITO));
        restart();
        assertNull(app.library.get("content://other/secret.mkv"));
        assertEquals(0, app.library.get(FILM).position());
        app.library.progress(FILM, 5000, 100_000);
        assertEquals(1, app.history.entries().size());
    }

    private void keys(boolean access) {
        app.keys = new ServiceKeys(new MemorySecrets(), Runnable::run);
        app.keys.save(ServiceKeys.TRAKT, TraktSync.client("ID", "S"), kept -> {});
        if (!access) return;
        app.keys.save(ServiceKeys.TRAKT_ACCESS, "{\"token\":\"T\",\"refresh\":\"R\",\"expires\":" + Long.MAX_VALUE / 10 + "}", kept -> {});
        app.settings.set(HistoryPreferences.TRAKT, true);
    }

    @Test
    public void withoutSigningInNothingIsSent() {
        app.library.progress(FILM, 100_000, 100_000);
        app.trakt.start();
        keys(false);
        app.library.progress(EPISODE, 100_000, 100_000);
        app.trakt.start();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2));
        assertEquals(0, web.requests.size());
    }

    @Test
    public void signsInWithACodeAndSynchronizes() {
        keys(false);
        web.on("/oauth/device/code", 200, "{\"device_code\":\"D\",\"user_code\":\"ABCD1234\",\"verification_url\":\"https://trakt.tv/activate\",\"expires_in\":600,\"interval\":5}")
                .on("/oauth/device/token", 400, "")
                .on("/sync/watched/movies", 200, "[{\"last_watched_at\":\"2020-01-01T00:00:00Z\",\"movie\":{\"title\":\"The Matrix\",\"year\":1999,\"ids\":{\"tmdb\":603}}}]")
                .on("/sync/watched/shows", 200, "[]")
                .on("/sync/playback", 200, "[{\"progress\":50,\"paused_at\":\"2099-01-01T00:00:00Z\",\"type\":\"episode\",\"episode\":{\"season\":1,\"number\":2},\"show\":{\"title\":\"Dark\",\"year\":2017}}]")
                .on("/sync/history", 201, "{}");
        app.library.length(EPISODE, 100_000);
        String[] seen = new String[1];
        boolean[] done = new boolean[1];
        app.trakt.signIn(
                new TraktSync.SignIn() {
                    public void code(Trakt.Code code) {
                        seen[0] = code.user();
                    }

                    public void done(ServiceException.Reason failure) {
                        assertNull(failure);
                        done[0] = true;
                    }
                });
        Views.until(() -> seen[0] != null);
        assertEquals("ABCD1234", seen[0]);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5));
        Views.until(() -> web.last().address().endsWith("/oauth/device/token"));
        Views.idle();
        assertFalse(app.trakt.connected());
        web.on("/oauth/device/token", 200, "{\"access_token\":\"T\",\"refresh_token\":\"R\",\"expires_in\":7776000}");
        Views.until(
                () -> {
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
                    return done[0] && app.trakt.synced() > 0;
                });
        assertTrue("Finished elsewhere", app.files.get(FILM).watched());
        assertEquals("Paused elsewhere", 50_000, app.library.get(EPISODE).position());
        assertEquals("Not a sitting of its own", 0, app.history.entries().size());
        int asked = web.requests.size();
        app.trakt.signOut(() -> {});
        Views.until(() -> !app.trakt.connected());
        assertTrue(web.requests.get(asked).address().endsWith("/oauth/revoke"));
    }

    /** Without the comparison that may still follow the start of the app. */
    private List<WebService.Request> reports() {
        synchronized (web) {
            return web.requests.stream().filter(r -> r.method().equals("POST")).toList();
        }
    }

    @Test
    public void finishedAndPausedVideosAreReported() {
        keys(true);
        web.on("/sync/history", 201, "{}").on("/scrobble/pause", 201, "{}");
        app.library.progress(FILM, 40_000, 100_000);
        app.library.progress(FILM, 50_000, 100_000);
        assertEquals(0, reports().size());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));
        Views.until(() -> reports().size() == 1);
        assertTrue(reports().get(reports().size() - 1).body(), reports().get(reports().size() - 1).body().contains("\"progress\":50.0"));
        app.library.progress(EPISODE, 100_000, 100_000);
        Views.until(() -> reports().size() == 2);
        assertTrue(reports().get(reports().size() - 1).address().endsWith("/sync/history"));
        assertTrue(reports().get(reports().size() - 1).body(), reports().get(reports().size() - 1).body().contains("\"title\":\"Dark\",\"year\":2017"));
        app.settings.set(HistoryPreferences.INCOGNITO, true);
        app.library.progress(FILM, 100_000, 100_000);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));
        assertEquals(2, reports().size());
    }

    @Test
    public void whatCouldNotBeSentIsMadeUpFor() {
        keys(true);
        web.offline = true;
        app.library.progress(FILM, 100_000, 100_000);
        Views.until(() -> app.trakt.problem() != null);
        web.offline = false;
        web.on("/sync/watched/movies", 200, "[]").on("/sync/watched/shows", 200, "[]").on("/sync/playback", 200, "[]").on("/sync/history", 201, "{}");
        app.trakt.start();
        Views.until(() -> app.trakt.synced() > 0);
        assertTrue(web.last().address().endsWith("/sync/history"));
        assertTrue(web.last().body().contains("The Matrix"));
        assertNull(app.trakt.problem());
    }
}
