package dev.kadr;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.iptv.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;
import java.util.concurrent.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class IptvCatalogTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private Database database;
    private SQLiteDatabase db;
    private IptvCatalog catalog;
    private IptvCustom custom;
    private long source;

    @Before
    public void open() {
        database = new Database(context, () -> new Contents(List.of(), Map.of()));
        db = database.getWritableDatabase();
        catalog = new IptvCatalog(db);
        custom = new IptvCustom(db);
        source = source("Test");
    }

    @After
    public void close() {
        database.close();
    }

    private long source(String name) {
        db.execSQL(
                "INSERT INTO iptv_sources (name, type, format) VALUES (?, 'M3U', '')",
                new Object[] {name});
        return android.database.DatabaseUtils.longForQuery(
                db, "SELECT MAX(id) FROM iptv_sources", null);
    }

    static Channel channel(String name, String guide, String group, String address) {
        return new Channel(
                Names.id(guide) + "|" + Names.search(name),
                name,
                List.of(group),
                "",
                0,
                false,
                guide,
                name,
                0,
                null,
                List.of(new Stream(address)));
    }

    private void load(Channel... channels) {
        try (IptvImport next = new IptvImport(db, source, NameRules.NONE)) {
            for (Channel channel : channels) {
                next.group(new Group(Group.Kind.CHANNEL, channel.groups().get(0), channel.groups().get(0)));
                next.channel(channel);
            }
            next.commit(0, 1, false);
        }
    }

    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);

    private List<String> names(IptvFilter filter) {
        return catalog.page(filter, 0, 100).stream().map(IptvEntry::name).toList();
    }

    private IptvEntry entry(String name) {
        return catalog.page(CHANNELS.withHidden().search(name), 0, 1).get(0);
    }

    private long rows(String table) {
        return android.database.DatabaseUtils.queryNumEntries(db, table);
    }

    @Test
    public void upgradeKeepsLibraryOfVersionTwo() {
        database.close();
        context.deleteDatabase("kadr.db");
        try (SQLiteDatabase old =
                SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("kadr.db"), null)) {
            Database.migrate(old, 1);
            Database.migrate(old, 2);
            old.execSQL("INSERT INTO videos VALUES (1, 'a', 'Film', 5, 10, 1, 1)");
            old.setVersion(2);
        }
        open();
        assertEquals(5, database.read().videos().get(0).position());
        assertEquals(Database.VERSION, db.getVersion());
        assertTrue(db.isWriteAheadLoggingEnabled());
        load(channel("A", "", "TV", "http://h/1"));
        assertEquals(List.of("A"), names(CHANNELS));
    }

    @Test
    public void upgradeToVersionNineKeepsAppointments() {
        database.close();
        context.deleteDatabase("kadr.db");
        try (SQLiteDatabase old =
                SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("kadr.db"), null)) {
            for (int version = 1; version < 7; version++) Database.migrate(old, version);
            old.execSQL("INSERT INTO iptv_sources (id, name, type, format) VALUES (1, 'a', 'M3U_TEXT', 'TS')");
            old.execSQL(
                    "INSERT INTO appointments (purpose, source, key, channel, title, start, stop, due)"
                            + " VALUES ('REMINDER', 1, 'k', 'c', 't', 5, 9, 4)");
            old.setVersion(6);
        }
        open();
        assertEquals(1, rows("appointments"));
        for (String table : List.of("recordings", "recording_parts", "recording_rules"))
            assertEquals(table, 0, rows(table));
    }

    @Test
    public void upgradeToVersionSixKeepsGuideAndFilms() {
        database.close();
        context.deleteDatabase("kadr.db");
        try (SQLiteDatabase old =
                SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath("kadr.db"), null)) {
            for (int version = 1; version < 6; version++) Database.migrate(old, version);
            old.execSQL("INSERT INTO guides (id, name, address, priority) VALUES (1, 'g', '', 0)");
            old.execSQL("INSERT INTO guide_channels VALUES (1, 1, 0, 'a', 'A', 'a', 1)");
            old.execSQL(
                    "INSERT INTO programmes VALUES (1, 5, 9, 'Tatort', 'tatort', '', '', '', '', '')");
            old.setVersion(5);
        }
        open();
        assertEquals(1, rows("programmes"));
        assertEquals(
                "",
                android.database.DatabaseUtils.stringForQuery(
                        db, "SELECT rating FROM programmes", null));
        for (String table :
                List.of("appointments", "keywords", "iptv_progress", "iptv_watchlist", "iptv_details"))
            assertEquals(0, rows(table));
    }

    @Test
    public void startsWithoutAnyChannel() {
        assertEquals(0, catalog.count(CHANNELS));
    }

    @Test
    public void userChangesSurviveUpdateInOtherOrderAndGroup() {
        load(
                channel("A", "", "TV", "http://h/1"),
                channel("B", "", "TV", "http://h/2"),
                channel("C", "", "TV", "http://h/3"));
        custom.favorite(entry("b"), true);
        custom.rename(entry("a"), "Mein Sender");
        custom.renumber(entry("mein"), 7);
        custom.hide(entry("c"), true);
        custom.reorder(List.of(entry("b"), entry("mein")));
        assertEquals(List.of("B", "Mein Sender"), names(CHANNELS));

        load(
                channel("C", "", "New", "http://x/3"),
                channel("X", "", "New", "http://x/4"),
                channel("Y", "", "New", "http://x/5"),
                channel("A", "", "New", "http://x/1"),
                channel("B", "", "New", "http://x/2"));
        assertEquals(List.of("B"), names(CHANNELS.onlyFavorites()));
        assertEquals("B", names(CHANNELS).get(0));
        assertFalse(names(CHANNELS).contains("C"));
        assertTrue(names(CHANNELS.withHidden()).contains("C"));
        assertEquals(7, entry("mein").number());
        assertEquals("http://x/1", catalog.streams(entry("mein")).get(0).stream().address());

        custom.rename(entry("mein"), null);
        custom.renumber(entry("a"), null);
        assertEquals(0, entry("a").number());
        assertEquals("A", entry("a").name());
        assertEquals(0, catalog.count(CHANNELS.search("mein")));
    }

    @Test
    public void favoriteFollowsRenamedChannel() {
        load(
                channel("A", "a.de", "TV", "http://h/1"),
                channel("B", "", "TV", "http://h/2"),
                channel("Gone", "", "TV", "http://h/3"));
        for (String name : List.of("a", "b", "gone")) custom.favorite(entry(name), true);
        load(
                channel("Alpha", "a.de", "TV", "http://h/9"),
                channel("Beta", "", "TV", "http://h/2"));
        assertEquals(Set.of("Alpha", "Beta"), Set.copyOf(names(CHANNELS.onlyFavorites())));
        load(channel("Gone", "", "TV", "http://h/3"));
        assertEquals(List.of("Gone"), names(CHANNELS.onlyFavorites()));
    }

    @Test
    public void failedUpdateLeavesOldStateAndNoRemains() {
        load(channel("Old", "", "TV", "http://h/1"));
        IptvEntry old = entry("old");
        try (IptvImport next = new IptvImport(db, source, NameRules.NONE)) {
            for (int i = 0; i < IptvImport.BLOCK + 10; i++)
                next.channel(channel("New " + i, "", "TV", "http://h/n" + i));
            assertEquals(List.of("Old"), names(CHANNELS));
        }
        assertEquals(List.of(old), catalog.page(CHANNELS, 0, 10));
        assertEquals(1, rows("iptv_channels"));
        assertEquals(1, rows("iptv_streams"));
    }

    @Test
    public void remainsOfKilledImportAreRemoved() {
        load(channel("Old", "", "TV", "http://h/1"));
        IptvImport killed = new IptvImport(db, source, NameRules.NONE);
        for (int i = 0; i < IptvImport.BLOCK + 10; i++)
            killed.channel(channel("New " + i, "", "TV", "http://h/n" + i));
        load(channel("Next", "", "TV", "http://h/1"));
        assertEquals(List.of("Next"), names(CHANNELS));
        assertEquals(1, rows("iptv_channels"));
    }

    @Test
    public void slowSourceDoesNotBlockOtherWriters() throws Exception {
        db.execSQL("INSERT INTO videos VALUES (1, 'a', 'Film', 0, 10, 0, 1)");
        ExecutorService writer = Executors.newSingleThreadExecutor();
        try (IptvImport next = new IptvImport(db, source, NameRules.NONE)) {
            next.channel(channel("A", "", "TV", "http://h/1"));
            writer.submit(() -> save(5)).get(5, TimeUnit.SECONDS);
        } finally {
            writer.shutdown();
        }
        assertEquals(5, database.read().videos().get(0).position());
    }

    @Test
    public void repeatedKeyAddsVariant() {
        load(
                channel("A", "", "TV", "http://h/hd"),
                channel("B", "", "TV", "http://h/b"),
                channel("A", "", "TV", "http://h/sd"));
        assertEquals(List.of("A", "B"), names(CHANNELS));
        assertEquals(
                List.of("http://h/hd", "http://h/sd"),
                catalog.streams(entry("a")).stream().map(s -> s.stream().address()).toList());
    }

    @Test
    public void groupsCanBeHiddenAndSourcesCombined() {
        load(channel("A", "", "TV", "http://h/1"), channel("B", "", "Shop", "http://h/2"));
        long first = source;
        source = source("Second");
        load(channel("C", "", "TV", "http://h/3"));
        IptvFilter groups = IptvFilter.groups(Group.Kind.CHANNEL);
        assertEquals(List.of("TV", "Shop", "TV"), names(groups));
        IptvEntry shop = catalog.page(groups.in(first), 1, 1).get(0);
        assertEquals(List.of("B"), names(CHANNELS.group(shop.id())));
        custom.hide(shop, true);
        assertEquals(List.of("A", "C"), names(CHANNELS));
        assertEquals(2, catalog.count(CHANNELS));
        assertEquals(List.of("C"), names(CHANNELS.in(source)));
        assertEquals(0, catalog.count(IptvFilter.groups(Group.Kind.MOVIE)));
        assertNull(catalog.find(IptvKind.CHANNEL, first, "nope"));
        assertEquals("A", catalog.find(IptvKind.CHANNEL, first, "|a").name());
    }

    @Test
    public void keepsMoviesSeriesAndEpisodes() {
        Stream stream = new Stream("http://h/f", "4K", Map.of("Referer", "r"), Map.of());
        try (IptvImport next = new IptvImport(db, source, NameRules.NONE)) {
            next.group(new Group(Group.Kind.MOVIE, "1", "Neu"));
            next.group(new Group(Group.Kind.SERIES, "1", "Serien"));
            next.movie(new Movie("m", "Film", List.of("1"), "http://l", 1999, "7.5", "Plot", 60, stream));
            next.series(new Series("s", "Serie", List.of("1"), "", 2001, "", "Text"));
            next.episode("s", new Episode("e2", 1, 2, "Zwei", "", "", 0, stream));
            next.episode("s", new Episode("e1", 1, 1, "Eins", "", "", 0, stream));
            next.commit(3, 1, false);
        }
        IptvEntry movie = catalog.page(IptvFilter.of(IptvKind.MOVIE), 0, 9).get(0);
        assertEquals(new IptvDetails(1999, "7.5", "Plot", 60), catalog.details(movie));
        assertEquals(stream, catalog.streams(movie).get(0).stream());
        IptvEntry series = catalog.page(IptvFilter.of(IptvKind.SERIES).search("ser"), 0, 9).get(0);
        catalog.save(series, List.of(new Episode("e3", 2, 1, "Drei", "", "", 0, stream)));
        List<Season> seasons = catalog.seasons(series);
        assertEquals(2, seasons.size());
        assertEquals("Eins", seasons.get(0).episodes().get(0).title());
        assertEquals(List.of("Neu"), names(IptvFilter.groups(Group.Kind.MOVIE)));
    }

    @Test
    public void hundredThousandChannelsArePagedAndSearchedQuickly() throws Exception {
        int count = 100_000;
        StableKeys keys = new StableKeys();
        ExecutorService writer = Executors.newSingleThreadExecutor();
        db.execSQL("INSERT INTO videos VALUES (1, 'a', 'Film', 0, 10, 0, 1)");
        long slowest = 0;
        int saved = 0;
        long started = System.nanoTime();
        try (IptvImport next = new IptvImport(db, source, NameRules.NONE)) {
            Future<Long> write = null;
            for (int i = 0; i < count; i++) {
                String group = "Gruppe " + i % 200;
                String name = "Sender Euro" + (i % 3 == 0 ? "sport " : "news ") + i;
                next.group(new Group(Group.Kind.CHANNEL, group, group));
                next.channel(
                        new Channel(
                                keys.channel("", name, group),
                                name,
                                List.of(group),
                                "",
                                i,
                                false,
                                "",
                                name,
                                0,
                                null,
                                List.of(new Stream("http://h/" + i))));
                // Playback saves its position while the import is running.
                if (write == null || write.isDone()) {
                    if (write != null) slowest = Math.max(slowest, write.get());
                    saved++;
                    int position = i;
                    write = writer.submit(() -> save(position));
                }
            }
            assertTrue("Only " + saved, saved > 50);
            next.commit(0, 1, false);
            slowest = Math.max(slowest, write.get());
        } finally {
            writer.shutdown();
        }
        System.out.println(
                "Import ms " + (System.nanoTime() - started) / 1_000_000 + ", writes " + saved
                        + ", slowest ms " + slowest);
        assertTrue("Position was blocked for " + slowest + " ms", slowest < 1500);

        IptvFilter all = CHANNELS.in(source);
        assertEquals(count, catalog.count(all));
        fast(() -> assertEquals("Sender Euronews 99950", name(all, 99_950)));
        fast(() -> assertEquals("Sender Eurosport 99999", name(all.search("SPORT 99999"), 0)));
        fast(() -> assertEquals(50, catalog.page(CHANNELS.search("news"), 0, 50).size()));
        IptvEntry group = catalog.page(IptvFilter.groups(Group.Kind.CHANNEL), 5, 1).get(0);
        assertEquals(500, catalog.count(CHANNELS.group(group.id())));
        String plan = plan(all);
        assertTrue(plan, plan.contains("iptv_channels_sort"));
        assertFalse(plan, plan.contains("TEMP B-TREE"));
    }

    private String name(IptvFilter filter, int at) {
        return catalog.page(filter, at, 50).get(0).name();
    }

    private long save(int position) {
        long before = System.nanoTime();
        Transactions.run(
                db,
                () ->
                        Database.upsert(
                                db,
                                List.of(new Video("a", "Film", position, 10, false, List.of(), 1))));
        return (System.nanoTime() - before) / 1_000_000;
    }

    private static void fast(Runnable query) {
        long before = System.nanoTime();
        query.run();
        long millis = (System.nanoTime() - before) / 1_000_000;
        System.out.println("Query ms " + millis);
        assertTrue("Took " + millis + " ms", millis < 1000);
    }

    private String plan(IptvFilter filter) {
        StringBuilder result = new StringBuilder();
        try (Cursor c =
                db.rawQuery(
                        "EXPLAIN QUERY PLAN SELECT e.name FROM iptv_channels e WHERE e.source = ?"
                                + " AND e.generation = (SELECT generation FROM iptv_sources WHERE id"
                                + " = ?) AND e.hidden = 0 ORDER BY e.sort LIMIT 50",
                        new String[] {"" + filter.source(), "" + filter.source()})) {
            while (c.moveToNext()) result.append(c.getString(3)).append('\n');
        }
        return result.toString();
    }

    private static Movie movie(String key, String rating, int year, long added) {
        return new Movie(
                key, "Film " + key, List.of(), "", year, rating, "", 0, new Stream("http://h/" + key),
                added);
    }

    @Test
    public void filmsAreSortedAndFoundAgain() {
        IptvFilter films = IptvFilter.of(IptvKind.MOVIE);
        try (IptvImport next = new IptvImport(db, source, NameRules.NONE)) {
            next.movie(movie("c", "7,5", 1990, 10));
            next.movie(movie("a", "10", 2020, 30));
            next.movie(movie("b", "", 2005, 20));
            next.commit(0, 1, false);
        }
        assertEquals(List.of("Film c", "Film a", "Film b"), names(films));
        assertEquals(List.of("Film a", "Film b", "Film c"), names(films.sorted(IptvOrder.NEWEST)));
        assertEquals(List.of("Film a", "Film c", "Film b"), names(films.sorted(IptvOrder.RATING)));
        assertEquals(List.of("Film a", "Film b", "Film c"), names(films.sorted(IptvOrder.YEAR)));
        assertEquals(List.of("Film a", "Film b", "Film c"), names(films.sorted(IptvOrder.NAME)));

        List<IptvEntry> all = catalog.page(films, 0, 9);
        IptvProgress progress = new IptvProgress(db);
        progress.save(all.get(0), "", 50_000, 100_000, 1);
        progress.save(all.get(1), "", 50_000, 100_000, 2);
        progress.save(all.get(2), "", 99_000, 100_000, 3);
        assertEquals(List.of("Film a", "Film c"), names(films.shelf(IptvShelf.CONTINUE)));
        Watchlist watchlist = new Watchlist(db);
        watchlist.set(all.get(2), true, 5);
        assertTrue(watchlist.contains(all.get(2)));
        assertEquals(List.of("Film b"), names(films.shelf(IptvShelf.WATCHLIST)));
        assertEquals(1, catalog.count(films.shelf(IptvShelf.WATCHLIST)));
        watchlist.set(all.get(2), false, 5);
        assertEquals(List.of(), names(films.shelf(IptvShelf.WATCHLIST)));
    }
}
