package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.*;
import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;
import android.view.View;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class ProfilesTest extends Layouts {
    private static final long HOUR = 3_600_000;
    private static final long NOW = System.currentTimeMillis() / 1000 * 1000;
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private static final IptvFilter GROUPS = IptvFilter.groups(Group.Kind.CHANNEL);
    private Kadr app;
    private IptvFixture fixture;
    private Parental parental;
    private FakeVideoEngine engine;
    private PlaybackService service;

    public ProfilesTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        app.plan();
        parental = app.iptv.parental;
        list("Kino XXX");
        settle();
    }

    @After
    public void close() {
        app.pin.clear();
        fixture.close();
    }

    private void list(String last) {
        fixture.page(
                "/list",
                "#EXTM3U\n"
                        + entry("a", "Kinder", "Maus")
                        + entry("b", "Krimi", "Tatort TV")
                        + entry("c", "Krimi", "Krimi 2")
                        + entry("d", "Film", last));
        fixture.add(IptvDraft.address("TV", new IptvAccess(fixture.root + "/list")));
    }

    private static String entry(String id, String group, String name) {
        return "#EXTINF:-1 tvg-id=\"" + id + "\" group-title=\"" + group + "\"," + name
                + "\nhttp://h/" + id + "\n";
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private List<Profile> profiles() {
        return fixture.<List<Profile>>await(
                done -> fixture.iptv.<List<Profile>>profiles(Profiles::list, null, done));
    }

    private Profile child() {
        parental.create("Kind", () -> {});
        settle();
        Profile created = profiles().get(profiles().size() - 1);
        parental.activate(created, () -> {});
        settle();
        return profiles().get(profiles().size() - 1);
    }

    private IptvEntry channel(String name) {
        return fixture.page(CHANNELS.withLocked(true)).stream()
                .filter(each -> each.name().equals(name))
                .findFirst()
                .get();
    }

    private void lock(IptvEntry entry, boolean locked) {
        parental.lock(List.of(entry), locked, () -> {});
        settle();
    }

    private void rules(int age, String words, boolean listed, boolean settings) {
        parental.change(parental.profile().with(age, words, listed, settings), () -> {});
        settle();
    }

    private void change(java.util.function.Consumer<IptvCustom> change) {
        fixture.iptv.change(change, () -> {});
        settle();
    }

    @Test
    public void everybodyHasFavouritesAndHistoryOfTheirOwn() {
        oneLanguageIsEnough();
        IptvEntry crime = channel("Tatort TV"), mouse = channel("Maus");
        change(custom -> custom.favorite(crime, true));
        watch(crime, 5);
        Profile first = profiles().get(0);
        child();
        assertEquals(List.of(), fixture.names(CHANNELS.onlyFavorites()));
        assertEquals(List.of(), fixture.names(CHANNELS.watched()));
        assertEquals(0L, position(crime));
        change(custom -> custom.favorite(mouse, true));
        change(custom -> custom.rename(mouse, "Die Maus"));
        watch(mouse, 7);
        parental.activate(first, () -> {});
        settle();
        assertEquals(List.of("Tatort TV"), fixture.names(CHANNELS.onlyFavorites()));
        assertEquals(List.of("Tatort TV"), fixture.names(CHANNELS.watched()));
        assertEquals(500_000L, position(crime));
        assertEquals("Names are the same for all", "Die Maus", fixture.names(CHANNELS).get(0));
        fixture.update(crime.source());
        parental.activate(profiles().get(1), () -> {});
        settle();
        assertEquals(List.of("Die Maus"), fixture.names(CHANNELS.onlyFavorites()));
        parental.delete(profiles().get(0), () -> {});
        settle();
        assertEquals(1, profiles().size());
        parental.delete(profiles().get(0), () -> {});
        settle();
        assertEquals("Somebody has to stay", 1, profiles().size());
    }

    private void watch(IptvEntry entry, long now) {
        fixture.iptv.lists(
                lists -> {
                    lists.watched(entry, now);
                    return true;
                },
                false,
                done -> {});
        fixture.iptv.progress(
                progress -> {
                    progress.save(entry, "1", 500_000, 1_000_000, now);
                    return true;
                },
                false,
                done -> {});
        settle();
    }

    private long position(IptvEntry entry) {
        return fixture.<Long>await(
                done -> fixture.iptv.progress(p -> p.of(entry, "1").position(), 0L, done));
    }

    @Test
    public void lockedEntriesAreNowhereToBeFound() {
        oneLanguageIsEnough();
        watch(channel("Krimi 2"), 5);
        child();
        IptvEntry crime =
                fixture.page(GROUPS).stream()
                        .filter(each -> each.name().equals("Krimi"))
                        .findFirst()
                        .get();
        watch(channel("Krimi 2"), 5);
        guide();
        app.reminders.add(app.reminders.plan(broadcast("Tatort TV"), 5, false), () -> {});
        app.recordings.add(app.recordings.plan(broadcast("Tatort TV"), 0, 0), () -> {});
        settle();
        assertEquals(1, reminders().size());
        lock(crime, true);
        assertEquals(List.of("Maus", "Kino XXX"), fixture.names(CHANNELS));
        assertEquals(List.of("Kinder", "Film"), fixture.names(GROUPS));
        assertEquals(List.of(), fixture.names(CHANNELS.search("tatort")));
        assertEquals(List.of(), fixture.names(CHANNELS.watched()));
        assertEquals(List.of(), fixture.names(CHANNELS.group(crime.id())));
        assertEquals("Programmes neither", 0, hits("Mord").size());
        assertEquals(1, hits("Lach").size());
        assertEquals(List.of(), reminders());
        assertEquals(
                List.of(),
                fixture.<List<Appointment>>await(
                        done -> app.planner.list(Recordings.PURPOSE, done)));
        assertNull(
                "Not even by its key",
                fixture.<IptvEntry>await(
                        done ->
                                fixture.iptv.read(
                                        c -> c.find(IptvKind.CHANNEL, crime.source(), keyOf()),
                                        null,
                                        done)));
        fixture.update(crime.source());
        assertEquals("After an update", 2, fixture.names(CHANNELS).size());
        lock(channel("Krimi 2"), false);
        assertEquals(List.of("Maus", "Krimi 2", "Kino XXX"), fixture.names(CHANNELS));
        parental.unlock();
        assertEquals(4, fixture.names(CHANNELS).size());
        assertEquals(1, reminders().size());
        parental.activate(profiles().get(0), () -> {});
        settle();
        assertEquals("Only for the child", 4, fixture.names(CHANNELS).size());
        assertTrue(parental.concealing());
    }

    private String keyOf() {
        return fixture.page(CHANNELS.withLocked(true)).get(1).key();
    }

    private List<Appointment> reminders() {
        return fixture.<List<Appointment>>await(app.reminders::list);
    }

    private List<IptvGuides.Hit> hits(String text) {
        return fixture.<List<IptvGuides.Hit>>await(
                done ->
                        fixture.iptv.<List<IptvGuides.Hit>>guides(
                                guides -> guides.search(text, NOW, 10), null, done));
    }

    private Broadcast broadcast(String name) {
        return new Broadcast(
                channel(name),
                new Programme(
                        "b", NOW + 2 * HOUR, NOW + 3 * HOUR, "Mord", "", "", "", "", "", "16"));
    }

    private static String programme(String channel, String title, long start, String age) {
        DateTimeFormatter format =
                DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").withZone(ZoneOffset.UTC);
        return "<programme channel=\"" + channel + "\" start=\""
                + format.format(Instant.ofEpochMilli(start)) + "\" stop=\""
                + format.format(Instant.ofEpochMilli(start + HOUR)) + "\"><title>" + title
                + "</title><rating><value>" + age + "</value></rating></programme>";
    }

    private void guide() {
        fixture.page(
                "/g",
                "<tv>"
                        + programme("a", "Lachgeschichten", NOW - HOUR / 2, "0")
                        + programme("a", "Spätfilm", NOW + HOUR / 2, "FSK 16")
                        + programme("b", "Mord", NOW - HOUR / 2, "16")
                        + "</tv>");
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
    }

    @Test
    public void wordsAndAgesLockByThemselves() {
        oneLanguageIsEnough();
        guide();
        child();
        rules(12, "xxx, krimi", false, false);
        assertEquals("Whole words of names and groups", List.of("Maus"), fixture.names(CHANNELS));
        assertEquals(0, hits("Spätfilm").size());
        assertEquals(1, hits("Lach").size());
        list("Neu XXX");
        assertFalse(
                "New channels as well",
                fixture.names(CHANNELS).stream().anyMatch(name -> name.contains("XXX")));
        rules(16, "", false, false);
        assertEquals(1, hits("Spätfilm").size());
        assertTrue(fixture.names(CHANNELS).contains("Neu XXX"));
    }

    private void play(IptvEntry entry) {
        app.engines =
                (context, listener) -> {
                    engine = new FakeVideoEngine(listener);
                    engine.length = 0;
                    return engine;
                };
        if (service == null) service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        app.live = new LiveRequest(CHANNELS, 0, entry);
        Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("live")).setup();
        pass();
    }

    private void pass() {
        for (int i = 0; i < 3; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
            if (engine != null) engine.advance(400);
        }
    }

    @Test
    public void playerRefusesWhatIsLocked() {
        oneLanguageIsEnough();
        guide();
        app.pin.set("2468");
        child();
        rules(12, "", false, false);
        play(channel("Tatort TV"));
        assertTrue("From age 16", service.live.restricted());
        assertFalse(service.session.active());
        assertTrue(service.live.programmes().isEmpty());
        service.toggle();
        assertFalse(service.session.active());
        enter("2468");
        assertFalse(service.live.restricted());
        assertTrue(engine.playing());
        parental.lock();
        lock(channel("Krimi 2"), true);
        int opened = engine.loaded.size();
        service.live.play(new LiveRequest(CHANNELS, 0, channel("Krimi 2")));
        pass();
        assertTrue(service.live.restricted());
        assertEquals("Not even opened", opened, engine.loaded.size());
        service.live.play(new LiveRequest(CHANNELS, 0, channel("Maus")));
        pass();
        assertEquals("http://h/a", engine.loaded.get(engine.loaded.size() - 1));
    }

    private void enter(String pin) {
        Views.input().setError(null);
        Views.input().setText(pin);
        Views.press(AlertDialog.BUTTON_POSITIVE);
        AlertDialog asked = Views.dialog();
        Views.until(() -> !asked.isShowing() || Views.input().getError() != null);
        pass();
    }

    @Test
    public void leavingALimitedProfileNeedsThePin() {
        oneLanguageIsEnough();
        app.pin.set("2468");
        child();
        rules(6, "", false, true);
        ProfilesActivity screen =
                Robolectric.buildActivity(ProfilesActivity.class).setup().get();
        settle();
        Views.row(root(screen), app.getString(R.string.profile_first)).performClick();
        settle();
        assertFalse(profiles().get(0).active());
        enter("1111");
        assertFalse(profiles().get(0).active());
        enter("2468");
        assertTrue(profiles().get(0).active());
        assertFalse("The PIN does not open the next profile", parental.unlocked());
    }

    @Test
    public void settingsCanBeLocked() {
        oneLanguageIsEnough();
        app.pin.set("2468");
        SettingsActivity free = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settle();
        assertEquals(View.VISIBLE, free.findViewById(android.R.id.content).getVisibility());
        child();
        rules(0, "", false, true);
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        settle();
        assertEquals(View.INVISIBLE, screen.findViewById(android.R.id.content).getVisibility());
        Views.press(AlertDialog.BUTTON_NEGATIVE);
        assertTrue(screen.isFinishing());
        SourcesActivity sources = Robolectric.buildActivity(SourcesActivity.class).setup().get();
        settle();
        enter("2468");
        assertEquals(View.VISIBLE, sources.findViewById(android.R.id.content).getVisibility());
        assertFalse(sources.isFinishing());
    }

    private static View root(android.app.Activity screen) {
        return screen.getWindow().getDecorView();
    }

    @Test
    public void screensFit() throws Exception {
        app.pin.set("2468");
        Profile child = child();
        rules(12, "xxx", true, true);
        lock(channel("Tatort TV"), true);
        ProfilesActivity screen =
                Robolectric.buildActivity(ProfilesActivity.class).setup().get();
        settle();
        layout(screen, 320, 700, "profiles");
        parental.unlock();
        Views.row(root(screen), app.getString(R.string.more)).performClick();
        Views.choose(0);
        layout(Views.dialog(), "dialog-profile-rules");
        parental.lock();
        LiveActivity live = Robolectric.buildActivity(LiveActivity.class).setup().get();
        settle();
        layout(live, 320, 568, "live-locked");
        assertEquals(child.id(), parental.profile().id());
    }

    @Test
    public void upgradeKeepsEverythingForTheFirstProfile() {
        oneLanguageIsEnough();
        android.content.Context context = RuntimeEnvironment.getApplication();
        java.io.File file = context.getDatabasePath("old.db");
        file.delete();
        try (SQLiteDatabase old = SQLiteDatabase.openOrCreateDatabase(file, null)) {
            for (int version = 1; version <= 8; version++) Database.migrate(old, version);
            old.execSQL(
                    "INSERT INTO iptv_sources (id, name, type, format) VALUES (1, 'a', 'M3U_TEXT',"
                            + " 'TS')");
            old.execSQL(
                    "INSERT INTO iptv_custom (source, kind, key, favorite, hidden, name) VALUES"
                            + " (1, 'CHANNEL', 'k', 1, 0, 'Mein'), (1, 'CHANNEL', 'l', 0, 1, NULL)");
            old.execSQL("INSERT INTO iptv_recent VALUES (1, 'CHANNEL', 'k', 77)");
            old.execSQL("INSERT INTO iptv_progress VALUES (1, 'MOVIE', 'm', '', 5, 10, 0, 88)");
            old.execSQL("INSERT INTO iptv_progress VALUES (1, 'MOVIE', 'm', 'x', 6, 10, 1, 89)");
            old.execSQL("INSERT INTO iptv_watchlist VALUES (1, 'MOVIE', 'm', 99)");
            Database.migrate(old, 9);
            assertEquals("1|", row(old, "SELECT id, name FROM iptv_profiles WHERE active = 1"));
            assertEquals(
                    "k|1|0|Mein",
                    row(old, "SELECT key, favorite, hidden, name FROM iptv_custom WHERE key = 'k'"));
            assertEquals("1|1|CHANNEL|k", row(old, "SELECT * FROM iptv_favorites"));
            assertEquals("1|1|CHANNEL|k|77", row(old, "SELECT * FROM iptv_recent"));
            assertEquals(
                    "1|1|MOVIE|m||5|10|0|88;1|1|MOVIE|m|x|6|10|1|89",
                    row(old, "SELECT * FROM iptv_progress ORDER BY part"));
            assertEquals("1|1|MOVIE|m|99", row(old, "SELECT * FROM iptv_watchlist"));
        }
    }

    private static String row(SQLiteDatabase db, String query) {
        StringJoiner rows = new StringJoiner(";");
        try (var c = db.rawQuery(query, null)) {
            while (c.moveToNext()) {
                StringJoiner row = new StringJoiner("|");
                for (int i = 0; i < c.getColumnCount(); i++) row.add(c.getString(i));
                rows.add(row.toString());
            }
        }
        return rows.toString();
    }

    @Test
    public void backupHasEveryProfile() {
        oneLanguageIsEnough();
        change(custom -> custom.favorite(channel("Tatort TV"), true));
        child();
        rules(12, "krimi", true, true);
        change(custom -> custom.favorite(channel("Maus"), true));
        watch(channel("Maus"), 7);
        lock(channel("Kino XXX"), true);
        IptvArchive.Content saved =
                fixture.<IptvArchive.Content>await(done -> fixture.iptv.archive(done));
        // Through text, as in a file.
        Object open = Json.read(Json.write(saved.open()));
        fixture.iptv.restore(open, saved.secrets(), true);
        settle();
        Profile again = parental.profile();
        parental.load(() -> {});
        settle();
        assertEquals(2, profiles().size());
        Profile active = profiles().stream().filter(Profile::active).findFirst().get();
        assertEquals("Kind", active.name());
        assertEquals("krimi", active.words());
        assertEquals(12, active.age());
        assertEquals(1, active.locks());
        assertEquals(again.id(), active.id());
        assertEquals(List.of("Maus"), fixture.names(CHANNELS));
        assertEquals(List.of("Maus"), fixture.names(CHANNELS.onlyFavorites()));
        assertEquals(List.of("Maus"), fixture.names(CHANNELS.watched()));
        parental.activate(profiles().get(0), () -> {});
        settle();
        assertEquals(List.of("Tatort TV"), fixture.names(CHANNELS.onlyFavorites()));
        assertEquals(List.of(), fixture.names(CHANNELS.watched()));
    }

    private Recording recorded(String channel, String title, String file) {
        long start = NOW - HOUR / 2;
        Programme programme =
                new Programme("b", start, NOW + HOUR / 2, title, "", "", "", "", "");
        Appointment what =
                RecordingPlan.of(programme, 0, 0, 0)
                        .at(new Broadcast(channel(channel), programme));
        RecordingStore store = fixture.iptv.recordings();
        long id = store.create(what, NOW, null);
        store.addPart(id, file);
        store.finish(id, null);
        app.library.add(file, title);
        parental.load(() -> {});
        settle();
        return store.find(id);
    }

    private List<String> recordings() {
        List<String> titles = new ArrayList<>();
        for (Recording each :
                fixture.<List<Recording>>await(
                        done ->
                                fixture.iptv.<List<Recording>>recordings(
                                        RecordingStore::list, null, done)))
            titles.add(each.title());
        Collections.sort(titles);
        return titles;
    }

    private List<String> library() {
        List<String> titles = new ArrayList<>();
        for (Video each : app.library.list("", false)) titles.add(each.title());
        Collections.sort(titles);
        return titles;
    }

    /** Everybody sees it, no matter whether the PIN was entered. */
    private void homeScreen(String... started) {
        shadowOf(app.getSystemService(android.app.UiModeManager.class))
                .setCurrentModeType(android.content.res.Configuration.UI_MODE_TYPE_TELEVISION);
        for (String each : started) app.library.progress(each, 60_000, 600_000);
        TvTest.home(app).update();
        assertEquals(List.of("Lachen"), TvTest.Home.titles());
        shadowOf(app.getSystemService(android.app.UiModeManager.class))
                .setCurrentModeType(android.content.res.Configuration.UI_MODE_TYPE_NORMAL);
    }

    @Test
    public void lockedRecordingsAreHiddenEverywhere() {
        oneLanguageIsEnough();
        Views.until(app.library::ready);
        app.pin.set("2468");
        guide();
        child();
        String dark = "content://test/dark", late = "content://test/late", fine = "content://test/fine";
        recorded("Krimi 2", "Dunkel", dark);
        recorded("Tatort TV", "Von Hand", late);
        recorded("Maus", "Lachen", fine);
        app.playlists.put("Alle", List.of(dark, late, fine));
        assertEquals(List.of("Dunkel", "Lachen", "Von Hand"), library());
        lock(channel("Krimi 2"), true);
        assertEquals(List.of("Lachen", "Von Hand"), library());
        assertEquals(List.of("Lachen", "Von Hand"), recordings());
        rules(12, "", false, false);
        assertEquals("The guide knows that it is from 16", List.of("Lachen"), library());
        assertEquals(List.of("Lachen"), recordings());
        assertEquals("Backups are complete", 3, app.library.everything().size());
        parental.unlock();
        assertEquals(3, library().size());
        assertEquals(3, recordings().size());
        homeScreen(dark, late, fine);
        parental.lock();
        assertTrue("Notifications outlive the PIN", parental.protects(dark));
        app.queue = List.of(fine, dark);
        service();
        PlayerActivity screen = player(dark);
        assertNull("Not without the PIN", service.session.current());
        enter("1111");
        assertNull(service.session.current());
        enter("2468");
        assertEquals(dark, service.session.current());
        assertFalse(screen.isFinishing());
        parental.lock();
        pass();
        assertFalse("Stops when the app is left", service.session.active());
        service.toggle();
        pass();
        assertFalse(service.session.active());
        app.library.remove(dark);
        app.library.remove(late);
        app.library.remove(fine);
        app.playlists.delete("Alle");
    }

    private void service() {
        app.engines =
                (context, listener) -> {
                    engine = new FakeVideoEngine(listener);
                    return engine;
                };
        service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
    }

    private PlayerActivity player(String uri) {
        PlayerActivity screen =
                Robolectric.buildActivity(
                                PlayerActivity.class,
                                new Intent().setData(android.net.Uri.parse(uri)))
                        .setup()
                        .get();
        pass();
        return screen;
    }

    @Test
    public void whatWasChosenBeforeTheLockIsRefusedAsWell() {
        oneLanguageIsEnough();
        app.pin.set("2468");
        IptvEntry crime = channel("Tatort TV"), mouse = channel("Maus");
        play(crime);
        assertTrue(engine.playing());
        service.live.play(new LiveRequest(CHANNELS, 0, mouse));
        pass();
        child();
        lock(channel("Tatort TV"), true);
        assertTrue(service.live.last());
        pass();
        assertTrue("The last channel of somebody else", service.live.restricted());
        assertEquals("Its connection is closed", -1, engine.position());
        service.live.play(new LiveRequest(CHANNELS, 0, mouse));
        pass();
        assertTrue(engine.playing());
        lock(channel("Maus"), true);
        pass();
        assertTrue("While it is on", service.live.restricted());
    }

    @Test
    public void lockedRecordingGetsTheOnlyConnection() {
        oneLanguageIsEnough();
        app.pin.set("2468");
        child();
        lock(channel("Tatort TV"), true);
        play(channel("Maus"));
        assertTrue(engine.playing());
        service.yieldTo(recorded("Tatort TV", "Spät", "content://test/x"));
        pass();
        assertTrue(service.live.occupied());
        assertEquals("Closed", -1, engine.position());
        app.library.remove("content://test/x");
    }

    @Test
    public void limitsCannotBeDeletedWithTheirSource() {
        oneLanguageIsEnough();
        app.pin.set("2468");
        child();
        boolean[] done = new boolean[1];
        ProfilesActivity screen = Robolectric.buildActivity(ProfilesActivity.class).setup().get();
        parental.permit(screen, () -> done[0] = true);
        assertTrue("Nothing is locked yet", done[0]);
        lock(channel("Maus"), true);
        done[0] = false;
        parental.permit(screen, () -> done[0] = true);
        assertFalse(done[0]);
        enter("2468");
        assertTrue(done[0]);
    }
}
