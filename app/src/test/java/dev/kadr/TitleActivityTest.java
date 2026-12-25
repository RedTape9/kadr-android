package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

public class TitleActivityTest extends Layouts {
    private Kadr app;
    private IptvFixture fixture;
    private final Map<String, String> answers = new HashMap<>();
    private final List<String> asked = new ArrayList<>();

    public TitleActivityTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.plan();
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        fixture.pages.put(
                "/player_api.php",
                query -> {
                    int at = query.indexOf("action=");
                    String action = at < 0 ? "" : query.substring(at + 7);
                    asked.add(action);
                    return answers.getOrDefault(action, "[]");
                });
        answers.put("", "{\"user_info\":{\"auth\":1,\"status\":\"Active\"}}");
        answers.put(
                "get_vod_streams",
                "[{\"stream_id\":7,\"name\":\"Metropolis\",\"rating\":\"8.3\",\"added\":\"1700000000\"}]");
        answers.put("get_series", "[{\"series_id\":4,\"name\":\"Dark\"}]");
        answers.put(
                "get_vod_info&vod_id=7",
                "{\"info\":{\"plot\":\"Eine Stadt der Zukunft.\",\"cast\":\"Brigitte Helm, Gustav"
                        + " Fr\u00f6hlich\",\"director\":\"Fritz Lang\",\"genre\":\"Science-Fiction\","
                        + "\"releasedate\":\"1927\",\"duration_secs\":8880,"
                        + "\"youtube_trailer\":\"abcdefghijk\"}}");
        StringBuilder episodes = new StringBuilder();
        for (int s = 1; s <= 2; s++) {
            episodes.append(s == 1 ? "" : ",").append("\"" + s + "\":[");
            for (int e = 1; e <= 3; e++)
                episodes.append(e == 1 ? "" : ",")
                        .append("{\"id\":\"" + s + e + "\",\"season\":" + s + ",\"episode_num\":" + e
                                + ",\"title\":\"Folge " + s + e + "\",\"info\":{\"duration_secs\":3000}}");
            episodes.append("]");
        }
        answers.put(
                "get_series_info&series_id=4",
                "{\"info\":{\"plot\":\"Winden.\",\"rating\":\"0\"},\"episodes\":{" + episodes + "}}");
        fixture.add(
                IptvDraft.xtream(
                        "TV",
                        new XtreamAccess(fixture.root, "u", "p"),
                        Map.of(),
                        XtreamSource.Format.TS));
        asked.clear();
    }

    @After
    public void close() {
        fixture.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private IptvEntry entry(IptvKind kind) {
        return fixture.page(IptvFilter.of(kind)).get(0);
    }

    private TitleActivity start(IptvKind kind) {
        TitleActivity screen =
                Robolectric.buildActivity(TitleActivity.class, TitleActivity.intent(app, entry(kind)))
                        .setup()
                        .get();
        settle();
        return screen;
    }

    private static List<View> views(TitleActivity screen, String label) {
        ArrayList<View> found = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(found, label, View.FIND_VIEWS_WITH_TEXT);
        return found;
    }

    @Test
    public void filmTellsEverythingOnRequest() throws Exception {
        TitleActivity screen = start(IptvKind.MOVIE);
        assertEquals("Only what was opened", List.of("get_vod_info&vod_id=7"), asked);
        View root = layout(screen, 320, 568, "film");
        bounds(root, "Metropolis");
        layout(screen, 320, 1100, "film-all");
        assertFalse(views(screen, "Fritz Lang").isEmpty());
        click(screen, R.string.film_trailer);
        assertEquals(
                "https://www.youtube.com/watch?v=abcdefghijk",
                shadowOf(screen).getNextStartedActivity().getDataString());
        click(screen, R.string.film_play);
        assertEquals("Metropolis", app.live.entry().name());
        asked.clear();
        start(IptvKind.MOVIE);
        assertEquals("Remembered", List.of(), asked);
    }

    @Test
    public void filmIsListedAndMarked() {
        oneLanguageIsEnough();
        TitleActivity screen = start(IptvKind.MOVIE);
        IptvFilter films = IptvFilter.of(IptvKind.MOVIE);
        click(screen, R.string.film_watchlist_add);
        settle();
        assertEquals(List.of("Metropolis"), fixture.names(films.shelf(IptvShelf.WATCHLIST)));
        assertFalse(views(screen, screen.getString(R.string.film_watchlist_remove)).isEmpty());
        click(screen, R.string.film_seen_mark);
        settle();
        assertFalse(views(screen, screen.getString(R.string.film_seen_clear)).isEmpty());
        long source = entry(IptvKind.MOVIE).source();
        fixture.update(source);
        assertEquals(
                "Survives an update",
                List.of("Metropolis"),
                fixture.names(films.shelf(IptvShelf.WATCHLIST)));
    }

    @Test
    public void seriesGoOnWhereTheyWereLeft() throws Exception {
        TitleActivity screen = start(IptvKind.SERIES);
        layout(screen, 320, 568, "series");
        View root = layout(screen, 320, 1000, "series-all");
        bounds(root, "1  ·  Folge 11");
        ListView list = (ListView) find(root, ListView.class);
        list.getOnItemLongClickListener().onItemLongClick(list, null, 3, 3);
        AlertDialog menu = ShadowAlertDialog.getLatestAlertDialog();
        layout(menu, "dialog-episode");
        // Everything up to the last episode of the first season.
        menu.getListView().performItemClick(null, 2, 2);
        settle();
        String next = Texts.ltr(screen, "S2 E1");
        views(screen, screen.getString(R.string.film_play_episode, next)).get(0).performClick();
        assertEquals("Folge 21", app.live.episode().title());
        views(screen, screen.getString(R.string.iptv_season, 1)).get(0).performClick();
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 1, 1);
        settle();
        bounds(layout(screen, 320, 1000, "series-all"), "2  ·  Folge 22");
        assertEquals(
                List.of("Dark"),
                fixture.names(IptvFilter.of(IptvKind.SERIES).shelf(IptvShelf.CONTINUE)));
    }

    @Test
    public void silentServerStillShowsWhatIsKnown() throws Exception {
        answers.remove("get_vod_info&vod_id=7");
        fixture.server.close();
        TitleActivity screen = start(IptvKind.MOVIE);
        layout(screen, 320, 800, "film-offline");
        assertFalse(views(screen, "Metropolis").isEmpty());
        assertNotNull(screen.getString(R.string.film_play));
        Intent none = shadowOf(screen).getNextStartedActivity();
        assertNull(none);
    }

    private void catalogue(FakeWeb web) {
        app.web = web;
        app.keys = new ServiceKeys(new MemorySecrets(), Runnable::run);
        app.keys.save(ServiceKeys.TMDB, "k".repeat(32), kept -> assertTrue(kept));
        app.settings.set(OnlinePreferences.TMDB, true);
    }

    private void await(TitleActivity screen, int label) {
        Views.until(
                () -> {
                    shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1));
                    return !views(screen, screen.getString(label)).isEmpty();
                });
    }

    @Test
    public void gapsAreFilledFromTheCatalogueOnRequestOnly() throws Exception {
        answers.put("get_vod_info&vod_id=7", "{\"info\":{\"plot\":\"Vom Anbieter.\"}}");
        FakeWeb web =
                new FakeWeb()
                        .on("/search/movie?", 200, "{\"results\":[{\"id\":19,\"title\":\"Metropolis\",\"release_date\":\"1927-01-10\"}]}")
                        .on("/movie/19?", 200, "{\"id\":19,\"title\":\"Metropolis\",\"release_date\":\"1927-01-10\",\"overview\":\"Vom Katalog.\","
                                + "\"genres\":[{\"name\":\"Drama\"}],\"credits\":{\"cast\":[{\"name\":\"Brigitte Helm\"}]}}");
        TitleActivity offline = start(IptvKind.MOVIE);
        assertTrue("Not without a key", views(offline, offline.getString(R.string.film_catalogue_ask)).isEmpty());
        catalogue(web);
        TitleActivity screen = start(IptvKind.MOVIE);
        assertEquals(List.of(), web.requests);
        click(screen, R.string.film_catalogue_ask);
        await(screen, R.string.film_catalogue_used);
        layout(screen, 320, 1200, "film-supplement");
        assertFalse(views(screen, "Brigitte Helm").isEmpty());
        assertFalse(views(screen, "1927").isEmpty());
        assertFalse("The provider comes first", views(screen, "Vom Anbieter.").isEmpty());
        assertTrue(views(screen, "Vom Katalog.").isEmpty());
        int asked = web.requests.size();
        assertFalse(views(start(IptvKind.MOVIE), "Brigitte Helm").isEmpty());
        assertEquals("Remembered", asked, web.requests.size());
        click(screen, R.string.film_catalogue_remove);
        settle();
        assertTrue(views(screen, "Brigitte Helm").isEmpty());
    }

    @Test
    public void unknownTitlesAndFailuresAreExplained() throws Exception {
        oneLanguageIsEnough();
        FakeWeb web = new FakeWeb().on("/search/tv?", 200, "{\"results\":[]}");
        catalogue(web);
        web.offline = true;
        TitleActivity screen = start(IptvKind.SERIES);
        click(screen, R.string.film_catalogue_ask);
        await(screen, R.string.film_catalogue_ask);
        assertTrue(views(screen, screen.getString(R.string.film_catalogue_nothing)).isEmpty());
        web.offline = false;
        click(screen, R.string.film_catalogue_ask);
        await(screen, R.string.film_catalogue_nothing);
        layout(screen, 320, 1200, "film-supplement-nothing");
    }
}
