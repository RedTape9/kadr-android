package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.Duration;
import java.util.*;

public class LiveTvTest extends Layouts {
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private Kadr app;
    private IptvFixture fixture;
    private FakeVideoEngine engine;
    private PlaybackService service;
    private PlayerActivity player;

    public LiveTvTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.plan();
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        app.engines =
                (context, listener) -> {
                    engine = new FakeVideoEngine(listener);
                    engine.length = 0;
                    return engine;
                };
        service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
    }

    @After
    public void close() {
        fixture.close();
    }

    private static String entry(String attributes, String name, String address) {
        return "#EXTINF:-1 " + attributes + "," + name + "\n" + address + "\n";
    }

    private void list(String... entries) {
        fixture.add(IptvDraft.text("TV", "#EXTM3U\n" + String.join("", entries)));
    }

    private void play(int index) {
        IptvEntry entry = fixture.page(CHANNELS).get(index);
        app.live = new LiveRequest(CHANNELS, index, entry);
        player =
                Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("live"))
                        .setup()
                        .get();
        pass(100);
    }

    private void pass(long milliseconds) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
        engine.advance(milliseconds);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    private String loaded() {
        return engine.loaded.get(engine.loaded.size() - 1);
    }

    private void three() {
        list(
                entry("tvg-chno=\"5\"", "Eins", "http://h/1"),
                entry("tvg-chno=\"6\"", "Zwei", "http://h/2"),
                entry("tvg-chno=\"12\"", "Drei", "http://h/3"));
    }

    @Test
    public void channelPlaysWithoutEnteringTheLibrary() {
        oneLanguageIsEnough();
        three();
        play(0);
        assertEquals("http://h/1", loaded());
        assertTrue(engine.playing());
        assertTrue(app.library.list("", false).isEmpty());
        assertEquals("Eins", service.live.request().title());
        assertTrue(service.live.switchTime() >= 0);
        assertEquals(List.of("Eins"), fixture.names(CHANNELS.watched()));
        service.preferences.chooseScale(Aspect.CROP);
        assertEquals(VideoChoices.NONE, app.remembered.get("http://h/1"));
        assertEquals(
                Aspect.CROP, app.remembered.get(service.live.request().name()).scale());
        player.finish();
    }

    private void swipe(float fromX, float fromY, float toX, float toY) {
        View surface = new View(player);
        surface.layout(0, 0, 1000, 500);
        LiveGestures gestures = new LiveGestures(player, surface);
        long down = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i <= 11; i++) {
            float share = Math.min(1, i / 10f);
            var event =
                    android.view.MotionEvent.obtain(
                            down,
                            down + i * 16,
                            i == 0 ? 0 : i == 11 ? 1 : 2,
                            fromX + (toX - fromX) * share,
                            fromY + (toY - fromY) * share,
                            0);
            gestures.handle(surface, event);
        }
        pass(400);
        pass(400);
    }

    @Test
    public void swipesChangeTheChannelInsteadOfSeeking() {
        oneLanguageIsEnough();
        three();
        play(0);
        swipe(500, 400, 500, 100);
        assertEquals("http://h/2", loaded());
        swipe(500, 100, 500, 400);
        assertEquals("http://h/1", loaded());
        swipe(800, 250, 300, 250);
        assertEquals("http://h/2", loaded());
        int loads = engine.loaded.size();
        swipe(100, 400, 100, 100);
        assertEquals("the left side stays for the brightness", loads, engine.loaded.size());
        player.finish();
    }

    @Test
    public void keysAndNumbersChangeTheChannel() {
        oneLanguageIsEnough();
        three();
        play(0);
        player.onKeyDown(KeyEvent.KEYCODE_CHANNEL_UP, null);
        pass(400);
        assertEquals("http://h/2", loaded());
        player.onKeyDown(KeyEvent.KEYCODE_CHANNEL_DOWN, null);
        player.onKeyDown(KeyEvent.KEYCODE_CHANNEL_DOWN, null);
        pass(400);
        assertFalse("Skipped channels are not opened", engine.loaded.size() > 3);
        player.onKeyDown(KeyEvent.KEYCODE_1, null);
        player.onKeyDown(KeyEvent.KEYCODE_2, null);
        pass(NumberEntry.PAUSE + 500);
        pass(400);
        assertEquals("http://h/3", loaded());
        player.onKeyDown(KeyEvent.KEYCODE_6, null);
        pass(NumberEntry.PAUSE + 500);
        pass(400);
        assertEquals("http://h/2", loaded());
        player.onKeyDown(KeyEvent.KEYCODE_LAST_CHANNEL, null);
        pass(400);
        assertEquals("http://h/3", loaded());
        service.step(1);
        pass(400);
        assertEquals("After the last comes the first", "http://h/1", loaded());
    }

    @Test
    public void failingStreamIsReplacedByTheNextVariant() {
        oneLanguageIsEnough();
        list(entry("", "ARD", "http://h/a"), entry("", "ARD", "http://h/b"));
        play(0);
        assertEquals("http://h/a", loaded());
        engine.fail(Failure.NETWORK);
        pass(100);
        assertEquals("http://h/b", loaded());
        assertTrue(service.session.active());
        engine.fail(Failure.NETWORK);
        pass(100);
        assertTrue("Both have failed, so wait", service.session.reconnecting());
        assertEquals(2, engine.loaded.size());
        pass(Reconnect.FIRST_DELAY + 500);
        assertEquals(3, engine.loaded.size());
    }

    @Test
    public void softwareStaysAfterTheConnectionWasLost() {
        oneLanguageIsEnough();
        list(entry("", "ARD", "http://h/a"), entry("", "ARD", "http://h/b"));
        play(0);
        assertEquals(Decoder.AUTO, engine.options.decoder());
        engine.pictures = 0;
        for (int i = 0; i < 20; i++) pass(250);
        assertEquals(List.of("http://h/a", "http://h/a"), engine.loaded);
        assertEquals(Decoder.SOFTWARE, engine.options.decoder());
        engine.fail(Failure.NETWORK);
        pass(100);
        assertEquals("The other address is the same channel", "http://h/b", loaded());
        assertEquals(Decoder.SOFTWARE, engine.options.decoder());
        engine.fail(Failure.NETWORK);
        pass(100);
        assertTrue("Reconnecting goes on as usual", service.session.reconnecting());
    }

    @Test
    public void headersBufferAndLimitsReachTheEngine() {
        oneLanguageIsEnough();
        String options = "#EXTVLCOPT:http-user-agent=TV\n#EXTVLCOPT:http-referrer=http://r/\n";
        list(
                "#EXTINF:-1,A\n" + options + "http://h/1|Cookie=a%3Db\n",
                entry("", "B", "udp://@239.1.1.1:1234"));
        app.settings.set(IptvPreferences.BUFFER, 2000);
        app.settings.set(IptvPreferences.LIMIT, 720);
        app.settings.set(IptvPreferences.LIMIT_METERED, 720);
        play(0);
        assertEquals("TV", engine.options.userAgent());
        assertEquals("http://r/", engine.options.referer());
        assertEquals(2000, engine.options.networkBuffer());
        assertEquals(720, engine.options.maxHeight());
        assertEquals(List.of("Cookie"), service.live.unsupportedHeaders());

        long source = fixture.page(CHANNELS).get(0).source();
        IptvOptions relay =
                new IptvOptions(0, false, 30, 1, 500, "http://router:4022", "proxy:80", false);
        fixture.<Boolean>await(
                done -> fixture.iptv.changeOptions(source, relay, () -> done.accept(true)));
        service.step(1);
        pass(400);
        assertEquals("http://router:4022/udp/239.1.1.1:1234", loaded());
        assertEquals("proxy:80", engine.options.proxy());
        assertEquals(500, engine.options.networkBuffer());
        assertEquals("", engine.options.userAgent());
        assertTrue(service.live.exclusive());
    }

    @Test
    public void radioContinuesInTheBackground() throws Exception {
        list(entry("radio=\"true\"", "Radio Eins", "http://h/r"), entry("", "TV", "http://h/t"));
        play(0);
        layout(player, 320, 568, "live-radio");
        assertTrue(service.continues());
        service.step(1);
        pass(400);
        assertFalse(service.continues());
    }

    @Test
    public void notificationWithoutChannelDoesNotShowAnEmptyPlayer() {
        oneLanguageIsEnough();
        PlayerActivity empty =
                Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("resume"))
                        .setup()
                        .get();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(empty.isFinishing());
    }

    @Test
    public void ordinaryVideoTakesThePlayerBack() {
        oneLanguageIsEnough();
        three();
        play(0);
        app.library.add("content://a/1", "Film");
        app.queue = List.of("content://a/1");
        Robolectric.buildActivity(
                        PlayerActivity.class,
                        new Intent().setData(android.net.Uri.parse("content://a/1")))
                .setup();
        pass(100);
        assertEquals("content://a/1", loaded());
        assertFalse(service.live.active());
        assertEquals("", engine.options.userAgent());
    }

    private Broadcast recorded(long ago, long length) {
        long start = (System.currentTimeMillis() - ago) / 1000 * 1000;
        Programme programme =
                new Programme("a", start, start + length, "Film", "", "", "", "", "");
        return new Broadcast(fixture.page(CHANNELS).get(0), programme);
    }

    private void replay(LiveRequest request) {
        app.live = request;
        player =
                Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("live"))
                        .setup()
                        .get();
        pass(100);
    }

    @Test
    public void pastProgrammeHasATimelineAndIsContinued() {
        oneLanguageIsEnough();
        list(entry("tvg-id=\"a\" catchup=\"append\" catchup-days=\"3\""
                + " catchup-source=\"?from={utc}\"", "Eins", "http://h/1"));
        Broadcast film = recorded(5 * 3_600_000, 3_600_000);
        long start = film.programme().start() / 1000;
        replay(LiveRequest.replay(film, false));
        assertEquals("http://h/1?from=" + start, loaded());
        assertFalse(service.live.channel());
        assertEquals(3_600_000, service.engine.duration());
        assertTrue(service.engine.seekable());
        service.session.seek(600_500);
        pass(5000);
        assertEquals("Opened anew at the wanted second", "http://h/1?from=" + (start + 601), loaded());
        assertEquals(606_000, service.engine.position(), 1000);
        pass(20_000);
        service.live.stop();
        shadowOf(Looper.getMainLooper()).idle();
        replay(LiveRequest.replay(film, false));
        String again = loaded();
        assertTrue(again, Long.parseLong(again.substring(16)) - start > 610);
        replay(LiveRequest.replay(film, true));
        assertEquals("http://h/1?from=" + start, loaded());
    }

    @Test
    public void archiveOfARunningProgrammeGrows() {
        oneLanguageIsEnough();
        list(entry("tvg-id=\"a\" catchup=\"append\" catchup-days=\"3\""
                + " catchup-source=\"?from={utc}\"", "Eins", "http://h/1"));
        Broadcast running = recorded(1_800_000, 3_600_000);
        replay(LiveRequest.replay(running, true));
        int opened = engine.loaded.size();
        pass(120_000);
        engine.end();
        assertEquals(opened + 1, engine.loaded.size());
        assertFalse(service.session.ended());
        engine.end();
        assertTrue("A broken archive is not asked forever", service.session.ended());
    }

    @Test
    public void episodesFollowAndFilmsAreContinued() {
        oneLanguageIsEnough();
        list(
                entry("", "Dark S01E01 Eins", "http://h/series/1.mp4"),
                entry("", "Dark S01E02 Zwei", "http://h/series/2.mp4"),
                entry("", "Film", "http://h/movie/1.mp4"));
        IptvEntry series = fixture.page(IptvFilter.of(IptvKind.SERIES)).get(0);
        Episode first =
                fixture.<List<Season>>await(
                                done -> fixture.iptv.read(c -> c.seasons(series), null, done))
                        .get(0)
                        .episodes()
                        .get(0);
        app.live = new LiveRequest(null, 0, series, first);
        engine = null;
        replay(app.live);
        engine.length = 60_000;
        assertEquals("http://h/series/1.mp4", loaded());
        engine.advance(60_000);
        pass(500);
        assertEquals("http://h/series/2.mp4", loaded());
        Map<String, IptvProgress.State> seen =
                fixture.<Map<String, IptvProgress.State>>await(
                        done -> fixture.iptv.progress(p -> p.of(series), null, done));
        assertTrue(seen.get(first.key()).finished());

        IptvEntry film = fixture.page(IptvFilter.of(IptvKind.MOVIE)).get(0);
        replay(new LiveRequest(null, 0, film));
        pass(30_000);
        service.live.stop();
        shadowOf(Looper.getMainLooper()).idle();
        replay(new LiveRequest(null, 0, film));
        assertTrue("Continues", engine.offsets.get(engine.offsets.size() - 1) >= 30_000);
        replay(new LiveRequest(null, 0, film).fromStart());
        assertEquals(0L, (long) engine.offsets.get(engine.offsets.size() - 1));
    }

    @Test
    public void portalNamesAFreshAddressForEveryStart() {
        oneLanguageIsEnough();
        int[] links = new int[1];
        fixture.pages.put(
                "/portal.php",
                query -> {
                    if (query.contains("handshake")) return "{\"js\":{\"token\":\"T\"}}";
                    if (query.contains("get_profile")) return "{\"js\":{\"id\":\"1\"}}";
                    if (query.contains("get_all_channels"))
                        return "{\"js\":{\"data\":[{\"id\":\"5\",\"name\":\"ARD\",\"cmd\":\"ffmpeg http://localhost/5\"}]}}";
                    if (query.contains("create_link"))
                        return "{\"js\":{\"cmd\":\"ffmpeg http://s/" + ++links[0] + "\"}}";
                    return "{\"js\":[]}";
                });
        Object result =
                fixture.add(
                        IptvDraft.server(
                                IptvType.PORTAL,
                                "TV",
                                new IptvAccess(fixture.root, "00:1A:79:12:34:56", "", Map.of())));
        assertTrue("" + result, result instanceof IptvResult);
        play(0);
        assertEquals("http://s/1", loaded());
        pass(4000);
        engine.fail(Failure.NETWORK);
        pass(400);
        assertEquals("http://s/2", loaded());
        assertEquals(
                "Nothing of it is stored",
                0,
                android.database.DatabaseUtils.longForQuery(
                        fixture.database.getReadableDatabase(),
                        "SELECT COUNT(*) FROM iptv_streams WHERE address LIKE '%1A%79%'"
                                + " OR address LIKE 'http%'",
                        null));
    }

    @Test
    public void unknownArchiveIsExplained() {
        oneLanguageIsEnough();
        list(entry("catchup=\"vod\" catchup-days=\"3\"", "Eins", "http://h/1"));
        replay(LiveRequest.replay(recorded(3_600_000, 60_000), true));
        assertTrue(service.live.missing());
        pass(500);
        assertEquals(
                app.getString(R.string.replay_failed),
                org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void informationAndListFitOverThePicture() throws Exception {
        list(
                entry("tvg-id=\"a\" tvg-chno=\"5\"", "Das Erste", "http://h/1"),
                entry("", "ZDF", "http://h/2"));
        long now = System.currentTimeMillis();
        StringBuilder guide = new StringBuilder("<tv>");
        for (int i = 0; i < 3; i++)
            guide.append("<programme channel=\"a\" start=\"")
                    .append(time(now + (i * 2 - 1) * 1_800_000L))
                    .append("\" stop=\"")
                    .append(time(now + (i * 2 + 1) * 1_800_000L))
                    .append("\"><title>Sendung ")
                    .append(i)
                    .append("</title></programme>");
        fixture.page("/g", guide + "</tv>");
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
        play(0);
        layout(player, 320, 568, "live-player");
        pass(400);
        View root = layout(player, 320, 568, "live-player");
        bounds(root, "5  ·  Das Erste");
        layout(player, 640, 300, "live-player-landscape");
        pass(400);
        View wide = layout(player, 640, 300, "live-player-landscape");
        assertTrue(
                bounds(wide, player.getString(R.string.pause)).bottom
                        <= bounds(wide, "5  ·  Das Erste").top);
        click(player, R.string.queue);
        for (int i = 0; i < 3; i++) {
            layout(player, 640, 300, "live-player-list");
            pass(100);
        }
        click(player, R.string.iptv_programme);
        layout(player, 640, 300, "live-player-programme");
        player.onBackPressed();
        assertFalse(player.isFinishing());
        player.onKeyDown(KeyEvent.KEYCODE_GUIDE, null);
        for (int i = 0; i < 4; i++) {
            pass(100);
            layout(player, 320, 568, "live-player-guide");
        }
        View picture = ((android.view.ViewGroup) root).getChildAt(0);
        assertEquals("The picture goes on in the corner", player.dp(167), picture.getWidth());
        assertTrue(engine.playing());
        player.onBackPressed();
        layout(player, 640, 300, "live-player-landscape");
        assertEquals(640, picture.getWidth());
        assertFalse(player.isFinishing());
        player.tap();
        click(player, R.string.more);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-live-menu");
        ShadowAlertDialog.getLatestAlertDialog()
                .getListView()
                .performItemClick(
                        null,
                        ShadowAlertDialog.getLatestAlertDialog().getListView().getCount() - 1,
                        0);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-live-info");
    }

    private static String time(long at) {
        return java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                .withZone(java.time.ZoneOffset.UTC)
                .format(java.time.Instant.ofEpochMilli(at));
    }

    private void pick(int label) {
        android.app.AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        var rows = dialog.getListView().getAdapter();
        for (int i = 0; i < rows.getCount(); i++)
            if (rows.getItem(i).toString().endsWith(player.getString(label))) {
                dialog.getListView().performItemClick(null, i, i);
                return;
            }
        fail(player.getString(label));
    }

    @Test
    public void filmsHaveAllFunctionsOfThePlayer() {
        oneLanguageIsEnough();
        list(entry("", "Film", "http://h/movie/1.mp4"));
        LiveRequest film =
                new LiveRequest(null, 0, fixture.page(IptvFilter.of(IptvKind.MOVIE)).get(0));
        app.live = film;
        player =
                Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("live"))
                        .setup()
                        .get();
        pass(100);
        engine.length = 600_000;
        pass(30_000);
        for (int label :
                new int[] {
                    R.string.chapters, R.string.marks, R.string.screenshot, R.string.info,
                    R.string.stats_show, R.string.kids_mode, R.string.iptv_buffer, R.string.bookmarks
                }) {
            player.panel.close();
            if (Views.all(player.getWindow().getDecorView(), player.getString(R.string.more)).isEmpty())
                player.tap();
            click(player, R.string.more);
            pick(label);
        }
        pick(R.string.bookmark_add);
        List<Long> marks = new FilmMarks(app).of(film.name());
        assertEquals(1, marks.size());
        assertTrue(marks.get(0) >= 30_000);
        new FilmMarks(app).flip(film.name(), marks.get(0));
        assertEquals(List.of(), new FilmMarks(app).of(film.name()));
        assertNull("Still no part of the library", app.library.get("http://h/movie/1.mp4"));
    }
}
