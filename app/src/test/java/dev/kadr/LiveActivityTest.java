package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.Duration;
import java.util.*;

public class LiveActivityTest extends Layouts {
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private Kadr app;
    private IptvFixture fixture;

    public LiveActivityTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.plan();
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
    }

    @After
    public void close() {
        fixture.close();
    }

    private void fill() {
        StringBuilder list = new StringBuilder("#EXTM3U\n");
        for (int i = 1; i <= 150; i++)
            list.append("#EXTINF:-1 tvg-id=\"c")
                    .append(i)
                    .append("\" tvg-chno=\"")
                    .append(i)
                    .append("\" group-title=\"")
                    .append(i % 2 == 0 ? "News" : "Sport")
                    .append("\",Sender ")
                    .append(i)
                    .append("\nhttp://h/")
                    .append(i)
                    .append('\n');
        list.append("#EXTINF:-1 group-title=\"Kino\",Film 1\nhttp://h/movie/1.mp4\n");
        list.append("#EXTINF:-1,Dark S01E01 Eins\nhttp://h/series/1.mp4\n");
        fixture.add(IptvDraft.text("TV", list.toString()));
        long now = System.currentTimeMillis();
        fixture.page(
                "/g",
                "<tv><programme channel=\"c1\" start=\"" + time(now - 1_800_000) + "\" stop=\""
                        + time(now + 1_800_000) + "\"><title>Tatort</title></programme>"
                        + "<programme channel=\"c2\" start=\"" + time(now + 3_600_000) + "\" stop=\""
                        + time(now + 7_200_000) + "\"><title>Tatort 2</title></programme></tv>");
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
    }

    private static String time(long at) {
        return java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                .withZone(java.time.ZoneOffset.UTC)
                .format(java.time.Instant.ofEpochMilli(at));
    }

    private LiveActivity start() {
        LiveActivity screen = Robolectric.buildActivity(LiveActivity.class).setup().get();
        settle();
        return screen;
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
    }

    /** Laying out makes the list ask for its rows, which are there in the next round. */
    private View show(LiveActivity screen, int width, int height, String name) throws Exception {
        for (int i = 0; i < 3; i++) {
            layout(screen, width, height, name);
            settle();
        }
        return layout(screen, width, height, name);
    }

    private static ListView list(View view, boolean groups) {
        if (view instanceof ListView list
                && list.getAdapter() instanceof GroupList == groups
                && !(list.getAdapter() instanceof SearchResults)) return list;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                ListView found = list(group.getChildAt(i), groups);
                if (found != null) return found;
            }
        return null;
    }

    private static AlertDialog dialog() {
        settle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private static void choose(String label) {
        ListView list = dialog().getListView();
        for (int i = 0; i < list.getCount(); i++)
            if (label.equals(list.getItemAtPosition(i))) {
                list.performItemClick(null, i, i);
                settle();
                return;
            }
        fail(label);
    }

    private static void press(ListView list, int index, boolean longer) {
        if (longer)
            list.getOnItemLongClickListener().onItemLongClick(list, null, index, index);
        else list.performItemClick(null, index, index);
        settle();
    }

    @Test
    public void startsWithAnInvitation() throws Exception {
        LiveActivity screen = start();
        View root = show(screen, 320, 568, "live-empty");
        ArrayList<View> found = new ArrayList<>();
        root.findViewsWithText(
                found, screen.getString(R.string.iptv_start_hint), View.FIND_VIEWS_WITH_TEXT);
        assertTrue(found.get(0).isShown());
        click(screen, R.string.iptv_source_add);
        Intent next = shadowOf(screen).getNextStartedActivity();
        assertEquals("dev.kadr.SourcesActivity", next.getComponent().getClassName());
    }

    @Test
    public void listsChannelsWithTheirProgramme() throws Exception {
        fill();
        LiveActivity screen = start();
        View root = show(screen, 320, 568, "live");
        assertEquals(150, list(root, false).getCount());
        bounds(root, "Sender 1");
        bounds(root, "Tatort");
        assertFalse(
                "Films have an area of their own",
                Views.shows(root, screen.getString(R.string.iptv_movies_tab)));
        screen =
                Robolectric.buildActivity(LiveActivity.class, LiveActivity.films(screen))
                        .setup()
                        .get();
        settle();
        root = show(screen, 320, 568, "live-movies");
        assertEquals(1, list(root, false).getCount());
        Views.row(root, screen.getString(R.string.iptv_series_tab)).performClick();
        settle();
        press(list(root, false), 0, false);
        show(screen, 320, 568, "live-series");
        press(list(root, false), 0, false);
        Intent details = shadowOf(screen).getNextStartedActivity();
        assertEquals("dev.kadr.TitleActivity", details.getComponent().getClassName());
        TitleActivity series =
                Robolectric.buildActivity(TitleActivity.class, details).setup().get();
        settle();
        ListView episodes =
                (ListView) find(series.getWindow().getDecorView(), ListView.class);
        episodes.performItemClick(null, episodes.getHeaderViewsCount(), 0);
        assertEquals("Eins", app.live.episode().title());
    }

    @Test
    public void groupsFilterTheListAndTappingPlays() throws Exception {
        fill();
        LiveActivity screen = start();
        View root = show(screen, 320, 568, "live");
        ArrayList<View> button = new ArrayList<>();
        String all = screen.getString(R.string.iptv_all);
        root.findViewsWithText(
                button,
                screen.getString(R.string.iptv_group_current, all),
                View.FIND_VIEWS_WITH_TEXT);
        button.get(0).performClick();
        settle();
        show(screen, 320, 568, "live-groups");
        // All, favourites, recent, Sport, News.
        press(list(root, true), 4, false);
        show(screen, 320, 568, "live-group");
        assertEquals(75, list(root, false).getCount());
        press(list(root, false), 1, false);
        assertEquals("Sender 4", app.live.entry().name());
        assertEquals(1, app.live.index());
        Intent player = shadowOf(screen).getNextStartedActivity();
        assertTrue(LiveLayer.wanted(player));
        assertNull("The address stays inside the app", player.getData());
    }

    @Test
    public void wideScreensShowGroupsBesideTheChannels() throws Exception {
        fill();
        RuntimeEnvironment.setQualifiers("+w800dp-h480dp-land");
        LiveActivity screen = start();
        assertEquals(800, screen.getResources().getConfiguration().screenWidthDp);
        View root = show(screen, 800, 480, "live-wide");
        assertTrue(list(root, true).isShown());
        assertTrue(list(root, false).isShown());
    }

    @Test
    public void everythingIsFoundAtOnce() throws Exception {
        fill();
        LiveActivity screen = start();
        click(screen, R.string.search);
        EditText search = (EditText) find(screen.getWindow().getDecorView(), EditText.class);
        search.setText("tatort");
        settle();
        View root = show(screen, 320, 568, "live-search");
        bounds(root, "Sender 1");
        bounds(root, screen.getString(R.string.iptv_programme));
        search.setText("zzz");
        settle();
        show(screen, 320, 568, "live-search-nothing");
    }

    @Test
    public void manyChannelsAreChangedAtOnce() throws Exception {
        fill();
        LiveActivity screen = start();
        View root = show(screen, 320, 568, "live");
        ListView list = list(root, false);
        press(list, 0, true);
        layout(dialog(), "dialog-channel");
        choose(screen.getString(R.string.iptv_select));
        press(list, 2, false);
        show(screen, 320, 568, "live-selection");
        click(screen, R.string.iptv_actions);
        layout(dialog(), "dialog-channels");
        choose(screen.getString(R.string.iptv_group_add));
        layout(dialog(), "dialog-group");
        dialog().getListView().performItemClick(null, 0, 0);
        AlertDialog form = dialog();
        ((EditText) find(form.getWindow().getDecorView(), EditText.class)).setText("Abends");
        form.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        settle();
        List<IptvList> lists =
                fixture.<List<IptvList>>await(
                        done -> fixture.iptv.<List<IptvList>>lists(IptvLists::list, null, done));
        assertEquals(
                List.of("Sender 1", "Sender 3"),
                fixture.names(CHANNELS.list(lists.get(0).id())));
    }

    @Test
    public void channelsMoveToWhereTheUserTaps() throws Exception {
        fill();
        LiveActivity screen = start();
        View root = show(screen, 320, 568, "live");
        press(list(root, false), 3, true);
        choose(screen.getString(R.string.iptv_move));
        show(screen, 320, 568, "live-moving");
        press(list(root, false), 1, false);
        assertEquals(
                List.of("Sender 1", "Sender 4", "Sender 2", "Sender 3"),
                fixture.names(CHANNELS).subList(0, 4));
        assertNull(shadowOf(screen).getNextStartedActivity());
    }

    @Test
    public void lastChannelComesBackIfWanted() {
        oneLanguageIsEnough();
        fill();
        IptvEntry fifth = fixture.page(CHANNELS).get(4);
        fixture.<Boolean>await(
                done ->
                        fixture.iptv.lists(
                                lists -> {
                                    lists.watched(fifth, 1);
                                    return true;
                                },
                                false,
                                done));
        assertNull(shadowOf(start()).getNextStartedActivity());
        app.settings.set(IptvPreferences.RESUME, true);
        assertNotNull(shadowOf(start()).getNextStartedActivity());
        assertEquals(4, app.live.index());

        Intent home = new Intent(Intent.ACTION_MAIN);
        LibraryActivity library =
                Robolectric.buildActivity(LibraryActivity.class, home).setup().get();
        settle();
        assertNull(shadowOf(library).getNextStartedActivity());
        app.settings.set(IptvPreferences.START, true);
        library = Robolectric.buildActivity(LibraryActivity.class, home).setup().get();
        settle();
        assertTrue(LiveLayer.wanted(shadowOf(library).getNextStartedActivity()));
    }
}
