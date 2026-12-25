package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.View;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.File;
import java.time.Duration;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "de")
public class SubtitleSearchTest {
    private static final String FILM = "content://test/The.Matrix.1999.1080p.mkv";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private final FakeWeb web = new FakeWeb();
    private FakeVideoEngine engine;
    private PlaybackService service;
    private PlayerActivity screen;

    @Before
    public void prepare() {
        Startup.finish(app);
        app.open(Runnable::run);
        Startup.finish(app);
        app.web = web;
        app.keys = new ServiceKeys(new MemorySecrets(), Runnable::run);
        app.engines = (context, listener) -> engine = new FakeVideoEngine(listener);
        app.library.add(FILM, "The.Matrix.1999.1080p.mkv");
        web.on("/subtitles?", 200, "{\"data\":[{\"attributes\":{\"language\":\"de\",\"release\":\"Matrix BluRay\",\"ratings\":8.5,\"download_count\":1200,\"moviehash_match\":true,\"files\":[{\"file_id\":7}]}}]}")
                .on("/login", 200, "{\"user\":{\"allowed_downloads\":20},\"token\":\"T1\"}")
                .on("/download", 200, "{\"link\":\"https://dl.example/x\",\"remaining\":19}")
                .on("/infos/user", 200, "{\"data\":{\"remaining_downloads\":3}}")
                .on("https://dl.example/x", 200, "1\n00:00:00,000 --> 00:00:50,000\nWach auf, Neo");
        play();
    }

    private void play() {
        service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        app.queue = List.of(FILM);
        screen =
                Robolectric.buildActivity(
                                PlayerActivity.class,
                                new Intent(app, PlayerActivity.class).setData(Uri.parse(FILM)))
                        .setup()
                        .get();
        for (int i = 0; i < 3; i++) {
            engine.advance(400);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        }
    }

    private void online() {
        Views.row(screen.getWindow().getDecorView(), screen.getString(R.string.subtitles)).performClick();
        Views.choose(1);
    }

    private void key() {
        app.keys.save(ServiceKeys.SUBTITLES, "KEY", kept -> {});
    }

    private String row(int index) {
        return Views.dialog().getListView().getAdapter().getItem(index).toString();
    }

    private void waitForResults() {
        Views.until(() -> !web.requests.isEmpty() && Views.dialog().getListView() != null && Views.dialog().getListView().getAdapter().getCount() == 3);
    }

    @Test
    public void withoutAKeyTheWayToTheSettingsIsShown() {
        online();
        Views.press(AlertDialog.BUTTON_POSITIVE);
        assertEquals(SettingsActivity.class.getName(), shadowOf(screen).getNextStartedActivity().getComponent().getClassName());
        assertEquals(0, web.requests.size());
    }

    @Test
    public void whatIsSentIsSaidBeforeTheFirstSearchOnly() {
        key();
        online();
        Views.press(AlertDialog.BUTTON_NEGATIVE);
        assertEquals(0, web.requests.size());
        online();
        Views.press(AlertDialog.BUTTON_POSITIVE);
        waitForResults();
        assertEquals(1, web.requests.size());
        String asked = web.last().address();
        assertTrue(asked, asked.contains("query=the%20matrix") && asked.contains("languages=de"));
        assertFalse(asked, asked.contains("1080p"));
        assertTrue(row(2), row(2).startsWith("Matrix BluRay") && row(2).contains("8,5") && row(2).contains(screen.getString(R.string.subtitles_exact)));
        online();
        Views.until(() -> web.requests.size() == 2);
    }

    @Test
    public void aDownloadStaysWithTheVideoAndShowsTheLimit() {
        key();
        app.settings.set(OnlinePreferences.SUBTITLES, true);
        online();
        waitForResults();
        Views.choose(2);
        assertTrue("An account is needed", web.requests.stream().noneMatch(r -> r.address().contains("/login")));
        app.keys.save(ServiceKeys.SUBTITLES_USER, SubtitleSearch.account("me", UUID.randomUUID().toString()), kept -> {});
        AlertDialog before = Views.dialog();
        online();
        Views.until(() -> Views.dialog() != before && Views.dialog().getListView().getAdapter().getCount() == 3 && row(2).startsWith("Matrix"));
        Views.choose(2);
        Views.until(() -> !service.captions.now(CaptionDeck.FIRST).isEmpty());
        assertEquals("Wach auf, Neo", service.captions.now(CaptionDeck.FIRST).get(0).text());
        assertEquals(screen.getString(R.string.opensubtitles_left_of, 19, 20), app.subtitles.limit(screen));
        assertTrue("Neither key nor login leave the service", web.last().headers().keySet().equals(Set.of("Accept")));
        File[] files = new File(app.getFilesDir(), "subtitles").listFiles();
        assertEquals(1, files.length);

        app.open(Runnable::run);
        Startup.finish(app);
        Views.idle();
        assertEquals("Matrix BluRay.srt", app.captions.kept(FILM).get(0).name());
    }

    @Test
    public void anExpiredLoginIsRenewedOnce() {
        key();
        app.keys.save(ServiceKeys.SUBTITLES_USER, SubtitleSearch.account("me", UUID.randomUUID().toString()), kept -> {});
        ServiceException.Reason[] failure = new ServiceException.Reason[1];
        boolean[] done = new boolean[1];
        app.subtitles.refreshLimit(reason -> done[0] = true);
        Views.until(() -> done[0]);
        assertEquals(2, web.requests.size());
        web.on("/infos/user", 401, "{}");
        done[0] = false;
        app.subtitles.refreshLimit(
                reason -> {
                    failure[0] = reason;
                    done[0] = true;
                });
        Views.until(() -> done[0]);
        assertEquals(ServiceException.Reason.LOGIN, failure[0]);
        assertEquals("Asked, signed in, asked", 5, web.requests.size());
    }
}
