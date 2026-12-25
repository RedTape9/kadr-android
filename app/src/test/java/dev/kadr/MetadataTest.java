package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.net.Uri;
import android.view.View;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class MetadataTest {
    private static final String SERIES =
            "{\"id\":70523,\"name\":\"Dark\",\"overview\":\"Winden\",\"first_air_date\":\"2017-12-01\",\"vote_average\":8.4}";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private final FakeWeb web = new FakeWeb();

    @Before
    public void prepare() {
        Startup.finish(app);
        app.open(Runnable::run); // writes at once, so that nothing is lost by a restart
        Startup.finish(app);
        app.web = web;
        app.keys = new ServiceKeys(new MemorySecrets(), Runnable::run);
        app.sync = new FolderSync(app, Runnable::run, Runnable::run);
        web.on("/search/tv?", 200, "{\"results\":[" + SERIES + "]}")
                .on("/tv/70523?", 200, SERIES)
                .on("/tv/70523/season/1", 200, "{\"episodes\":[{\"episode_number\":1,\"name\":\"Secrets\",\"overview\":\"p\"}]}")
                .on("/search/movie?", 200, "{\"results\":[{\"id\":603,\"title\":\"The Matrix\",\"release_date\":\"1999-03-31\"},{\"id\":9,\"title\":\"Other\"}]}")
                .on("/movie/603?", 200, "{\"id\":603,\"title\":\"The Matrix\",\"release_date\":\"1999-03-31\",\"overview\":\"Neo\"}")
                .on("/movie/9?", 200, "{\"id\":9,\"title\":\"Other\",\"overview\":\"Full\"}");
    }

    private void scan(String... files) {
        FakeDocuments.install(files);
        app.sync.add(FakeDocuments.TREE, added -> {});
        Views.idle();
    }

    private void turnOn() {
        app.keys.save(ServiceKeys.TMDB, "k".repeat(32), kept -> assertTrue(kept));
        app.settings.set(OnlinePreferences.TMDB, true);
        app.metadata.refresh();
    }

    private void content(String file, String text) {
        shadowOf(app.getContentResolver())
                .registerInputStreamSupplier(
                        Uri.parse(FakeDocuments.uri(file)),
                        () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    private MediaWork work(String file) {
        return app.metadata.work(FakeDocuments.uri(file));
    }

    private Titles.Title title(String file) {
        Titles titles = app.metadata.titles();
        Video video = app.library.get(FakeDocuments.uri(file));
        return titles.find(titles.key(video), app.library.list("", false));
    }

    @Test
    public void nothingIsAskedWithoutKeyAndConsent() {
        scan("Filme/The Matrix (1999).mkv", "Filme/Dark/Staffel 1/01.mkv");
        app.settings.set(OnlinePreferences.TMDB, true);
        app.metadata.refresh();
        Views.idle();
        app.settings.set(OnlinePreferences.TMDB, false);
        app.keys.save(ServiceKeys.TMDB, "k".repeat(32), kept -> {});
        app.metadata.refresh();
        Views.idle();
        assertEquals(0, web.requests.size());
        assertEquals("Names and seasons still work", "Dark", title("Filme/Dark/Staffel 1/01.mkv").name());
        assertEquals(1999, title("Filme/The Matrix (1999).mkv").year());
    }

    @Test
    public void filmsAndEpisodesAreFoundOnceAndKept() {
        scan("Filme/The Matrix (1999).mkv", "Filme/Dark.S01E01.mkv", "Filme/Dark.S01E02.mkv", "Filme/VID_20200101_101010.mp4");
        turnOn();
        Views.until(() -> work("Filme/The Matrix (1999).mkv") != null && work("Filme/Dark.S01E02.mkv") != null);
        assertEquals("Neo", work("Filme/The Matrix (1999).mkv").plot());
        assertEquals("Secrets", title("Filme/Dark.S01E01.mkv").parts().get(0).episode().title());
        assertEquals(2, title("Filme/Dark.S01E01.mkv").parts().size());
        assertTrue(web.requests.stream().noneMatch(r -> r.address().contains("VID")));
        int asked = web.requests.size();
        app.metadata.refresh();
        Views.idle();
        assertEquals("The language stays the same", asked, web.requests.size());

        app.open(Runnable::run);
        Startup.finish(app);
        Views.idle();
        assertEquals("The Matrix", work("Filme/The Matrix (1999).mkv").title());
        assertEquals("Secrets", title("Filme/Dark.S01E01.mkv").parts().get(0).episode().title());
    }

    @Test
    public void descriptionFilesAndPostersBesideTheVideoComeFirst() {
        scan("Filme/M/The Matrix (1999).mkv", "Filme/M/The Matrix (1999).nfo", "Filme/M/poster.jpg", "Filme/Dark/tvshow.nfo", "Filme/Dark/Staffel 1/01.mkv", "Filme/Dark/Staffel 1/01.nfo", "Filme/Dark/folder.jpg");
        content("Filme/M/The Matrix (1999).nfo", "<movie><title>Mein Matrix</title></movie>");
        content("Filme/Dark/tvshow.nfo", "<tvshow><title>Dark (lokal)</title></tvshow>");
        content("Filme/Dark/Staffel 1/01.nfo", "<episodedetails><title>Eins</title><season>1</season><episode>1</episode></episodedetails>");
        turnOn();
        Views.until(() -> work("Filme/M/The Matrix (1999).mkv") != null && work("Filme/Dark/Staffel 1/01.mkv") != null);
        assertEquals("Mein Matrix", work("Filme/M/The Matrix (1999).mkv").title());
        Titles.Title dark = title("Filme/Dark/Staffel 1/01.mkv");
        assertEquals("Dark (lokal)", dark.name());
        assertEquals("Eins", dark.parts().get(0).episode().title());
        assertEquals(FakeDocuments.uri("Filme/Dark/folder.jpg"), app.metadata.poster(dark));
        assertEquals(
                FakeDocuments.uri("Filme/M/poster.jpg"),
                app.metadata.poster(title("Filme/M/The Matrix (1999).mkv")));
        assertEquals(0, web.requests.size());
    }

    @Test
    public void aCorrectionStaysAndAppliesToTheSameName() {
        scan("Filme/The Matrix (1999).mkv", "Filme/A/The Matrix (1999).mp4");
        turnOn();
        Views.until(() -> work("Filme/The Matrix (1999).mkv") != null);
        MediaWork[] other = new MediaWork[1];
        app.metadata.search(MediaWork.Kind.MOVIE, "Other", 0, (found, failure) -> other[0] = found.get(1));
        Views.until(() -> other[0] != null);
        app.metadata.choose(title("Filme/The Matrix (1999).mkv"), other[0], -1, -1);
        Views.until(() -> work("Filme/A/The Matrix (1999).mp4").plot().equals("Full"));
        app.metadata.refresh();
        Views.idle();
        assertEquals("Other", work("Filme/The Matrix (1999).mkv").title());
        app.open(Runnable::run);
        Startup.finish(app);
        Views.idle();
        assertEquals("Other", work("Filme/The Matrix (1999).mkv").title());
        assertTrue(app.metadata.chosen(title("Filme/The Matrix (1999).mkv")));
    }

    @Test
    public void entriesOfTvSourcesUseTheSameCatalogue() {
        turnOn();
        app.metadata.request("iptv:1/MOVIE/7", MediaName.parse("DE | The Matrix (1999)"));
        Views.until(() -> app.metadata.work("iptv:1/MOVIE/7") != null);
        assertEquals("Neo", app.metadata.work("iptv:1/MOVIE/7").plot());
    }

    @Test
    public void aRefusedKeyIsReportedAndEndsTheSearch() {
        web.on("/search/movie?", 401, "{}");
        scan("Filme/A (1999).mkv", "Filme/B (1999).mkv");
        turnOn();
        Views.until(() -> app.metadata.problem() != null);
        assertEquals(ServiceException.Reason.KEY, app.metadata.problem());
        assertEquals(1, web.requests.size());
    }

    @Test
    public void theScreenShowsSeasonsAndPlaysTheNextEpisode() {
        scan("Filme/Dark.S01E02.mkv", "Filme/Dark.S01E01.mkv", "Filme/Dark.S02E01.mkv");
        app.library.progress(FakeDocuments.uri("Filme/Dark.S01E01.mkv"), 1000, 1000);
        app.settings.set(LibraryPreferences.VIEW, LibraryPreferences.View.POSTERS);
        LibraryActivity library = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        View root = library.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 1200);
        Views.row(root, "Dark").performClick();
        TitleActivity screen =
                Robolectric.buildActivity(
                                TitleActivity.class,
                                shadowOf(library).getNextStartedActivity())
                        .setup()
                        .get();
        View view = screen.getWindow().getDecorView();
        assertTrue(Views.shows(view, screen.getString(R.string.season, 2)));
        Views.row(view, screen.getString(R.string.play)).performClick();
        assertEquals(
                FakeDocuments.uri("Filme/Dark.S01E02.mkv"),
                shadowOf(screen).getNextStartedActivity().getDataString());
        assertEquals(3, app.queue.size());
    }
}
