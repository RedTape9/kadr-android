package dev.kadr;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.MediaWork.*;

import java.util.*;

/** Films and series, which videos they belong to, and the files beside the videos. */
final class MetaTables {
    record SavedCaptions(
            Map<String, List<CaptionDeck.Source>> files,
            Map<String, CaptionDeck.Choice> choices) {
        static final SavedCaptions NOTHING = new SavedCaptions(Map.of(), Map.of());
    }

    private MetaTables() {}

    static void create(SQLiteDatabase db) {
        db.execSQL(
                "CREATE TABLE works (id INTEGER PRIMARY KEY, origin TEXT NOT NULL,"
                        + " kind TEXT NOT NULL, key TEXT NOT NULL, language TEXT NOT NULL,"
                        + " title TEXT NOT NULL, original TEXT NOT NULL, year INTEGER NOT NULL,"
                        + " plot TEXT NOT NULL, rating REAL NOT NULL, genres TEXT NOT NULL,"
                        + " actors TEXT NOT NULL, poster TEXT NOT NULL, trailer TEXT NOT NULL,"
                        + " tmdb INTEGER NOT NULL, imdb TEXT NOT NULL,"
                        + " UNIQUE (origin, kind, key))");
        db.execSQL(
                "CREATE TABLE episodes (work INTEGER NOT NULL REFERENCES works(id)"
                        + " ON DELETE CASCADE, season INTEGER NOT NULL, number INTEGER NOT NULL,"
                        + " title TEXT NOT NULL, plot TEXT NOT NULL, picture TEXT NOT NULL,"
                        + " PRIMARY KEY (work, season, number)) WITHOUT ROWID");
        // The name is no foreign key, because entries of TV sources can be linked as well.
        db.execSQL(
                "CREATE TABLE links (name TEXT PRIMARY KEY, work INTEGER REFERENCES works(id)"
                        + " ON DELETE CASCADE, key TEXT NOT NULL, season INTEGER NOT NULL,"
                        + " episode INTEGER NOT NULL, trust TEXT NOT NULL,"
                        + " time INTEGER NOT NULL) WITHOUT ROWID");
        db.execSQL("CREATE INDEX links_of_work ON links (work)");
        db.execSQL(
                "CREATE TABLE sides (folder INTEGER NOT NULL REFERENCES folders(id)"
                        + " ON DELETE CASCADE, uri TEXT NOT NULL, name TEXT NOT NULL,"
                        + " path TEXT NOT NULL)");
        db.execSQL("CREATE INDEX sides_of_folder ON sides (folder)");
        db.execSQL(
                "CREATE TABLE captions (video TEXT NOT NULL, uri TEXT NOT NULL,"
                        + " name TEXT NOT NULL, language TEXT NOT NULL,"
                        + " PRIMARY KEY (video, uri)) WITHOUT ROWID");
        db.execSQL(
                "CREATE TABLE history (id INTEGER PRIMARY KEY, name TEXT NOT NULL,"
                        + " title TEXT NOT NULL, started INTEGER NOT NULL, ended INTEGER NOT NULL,"
                        + " position INTEGER NOT NULL, duration INTEGER NOT NULL,"
                        + " finished INTEGER NOT NULL, watched INTEGER NOT NULL)");
        // Null means nothing was picked, an empty text that none is wanted.
        db.execSQL(
                "CREATE TABLE caption_choices (video TEXT PRIMARY KEY, first TEXT, second TEXT,"
                        + " delay INTEGER NOT NULL, rate TEXT NOT NULL,"
                        + " second_delay INTEGER NOT NULL, second_rate TEXT NOT NULL)"
                        + " WITHOUT ROWID");
    }

    static Recognized.Saved read(SQLiteDatabase db) {
        Map<Long, Ref> refs = new HashMap<>();
        Map<MediaWork, String> works = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, origin, kind, key, language, title, original, year, plot,"
                                + " rating, genres, actors, poster, trailer, tmdb, imdb"
                                + " FROM works",
                        null)) {
            while (c.moveToNext()) {
                Ref ref =
                        new Ref(
                                Origin.valueOf(c.getString(1)),
                                Kind.valueOf(c.getString(2)),
                                c.getString(3));
                refs.put(c.getLong(0), ref);
                works.put(
                        new MediaWork(
                                ref,
                                c.getString(5),
                                c.getString(6),
                                c.getInt(7),
                                c.getString(8),
                                c.getDouble(9),
                                texts(c.getString(10)),
                                texts(c.getString(11)),
                                c.getString(12),
                                c.getString(13),
                                c.getLong(14),
                                c.getString(15)),
                        c.getString(4));
            }
        }
        Map<Ref, List<Episode>> episodes = new HashMap<>();
        try (Cursor c =
                db.rawQuery("SELECT work, season, number, title, plot, picture FROM episodes", null)) {
            while (c.moveToNext())
                episodes.computeIfAbsent(refs.get(c.getLong(0)), unused -> new ArrayList<>())
                        .add(
                                new Episode(
                                        c.getInt(1),
                                        c.getInt(2),
                                        c.getString(3),
                                        c.getString(4),
                                        c.getString(5)));
        }
        Map<String, Recognized.Link> links = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT name, work, key, season, episode, trust, time FROM links", null)) {
            while (c.moveToNext())
                links.put(
                        c.getString(0),
                        new Recognized.Link(
                                c.isNull(1) ? null : refs.get(c.getLong(1)),
                                c.getString(2),
                                c.getInt(3),
                                c.getInt(4),
                                Recognized.Trust.valueOf(c.getString(5)),
                                c.getLong(6)));
        }
        return new Recognized.Saved(works, episodes, links);
    }

    private static List<String> texts(String json) {
        List<String> result = new ArrayList<>();
        for (Object item : Json.list(Json.read(json))) result.add(Json.string(item));
        return result;
    }

    static Map<String, List<SideFile>> sides(SQLiteDatabase db) {
        Map<String, List<SideFile>> result = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT folders.uri, sides.uri, sides.name, path FROM sides"
                                + " JOIN folders ON folder = folders.id",
                        null)) {
            while (c.moveToNext())
                result.computeIfAbsent(c.getString(0), unused -> new ArrayList<>())
                        .add(new SideFile(c.getString(1), c.getString(2), c.getString(3)));
        }
        return result;
    }

    /** Must not replace the row, because its episodes and links would go with it. */
    static void saveWork(SQLiteDatabase db, MediaWork work, String language) {
        Object[] values = {
            language,
            work.title(),
            work.original(),
            work.year(),
            work.plot(),
            work.rating(),
            Json.write(work.genres()),
            Json.write(work.cast()),
            work.poster(),
            work.trailer(),
            work.tmdb(),
            work.imdb(),
            work.ref().origin().name(),
            work.ref().kind().name(),
            work.ref().id()
        };
        db.execSQL(
                "INSERT OR IGNORE INTO works (language, title, original, year, plot, rating,"
                        + " genres, actors, poster, trailer, tmdb, imdb, origin, kind, key)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                values);
        db.execSQL(
                "UPDATE works SET language = ?, title = ?, original = ?, year = ?, plot = ?,"
                        + " rating = ?, genres = ?, actors = ?, poster = ?, trailer = ?, tmdb = ?,"
                        + " imdb = ? WHERE origin = ? AND kind = ? AND key = ?",
                values);
    }

    static void saveEpisodes(SQLiteDatabase db, Ref series, int season, List<Episode> episodes) {
        String work = "(SELECT id FROM works WHERE origin = ? AND kind = ? AND key = ?)";
        String origin = series.origin().name(), kind = series.kind().name();
        db.execSQL(
                "DELETE FROM episodes WHERE season = ? AND work = " + work,
                new Object[] {season, origin, kind, series.id()});
        for (Episode episode : episodes)
            db.execSQL(
                    "INSERT OR REPLACE INTO episodes (season, number, title, plot, picture, work)"
                            + " SELECT ?, ?, ?, ?, ?, id FROM works"
                            + " WHERE origin = ? AND kind = ? AND key = ?",
                    new Object[] {
                        season,
                        episode.number(),
                        episode.title(),
                        episode.plot(),
                        episode.picture(),
                        origin,
                        kind,
                        series.id()
                    });
    }

    static void saveLink(SQLiteDatabase db, String name, Recognized.Link link) {
        db.execSQL("DELETE FROM links WHERE name = ?", new Object[] {name});
        if (link == null) return;
        Ref ref = link.ref();
        db.execSQL(
                "INSERT INTO links (name, work, key, season, episode, trust, time) VALUES (?,"
                        + " (SELECT id FROM works WHERE origin = ? AND kind = ? AND key = ?),"
                        + " ?, ?, ?, ?, ?)",
                new Object[] {
                    name,
                    ref == null ? "" : ref.origin().name(),
                    ref == null ? "" : ref.kind().name(),
                    ref == null ? "" : ref.id(),
                    link.key(),
                    link.season(),
                    link.episode(),
                    link.trust().name(),
                    link.time()
                });
    }

    static void clearLinks(SQLiteDatabase db, Recognized.Trust trust) {
        db.execSQL("DELETE FROM links WHERE trust = ?", new Object[] {trust.name()});
    }

    static void saveSides(SQLiteDatabase db, String folder, List<SideFile> sides) {
        db.execSQL(
                "DELETE FROM sides WHERE folder = (SELECT id FROM folders WHERE uri = ?)",
                new Object[] {folder});
        for (SideFile side : sides)
            db.execSQL(
                    "INSERT INTO sides (uri, name, path, folder)"
                            + " SELECT ?, ?, ?, id FROM folders WHERE uri = ?",
                    new Object[] {side.uri(), side.name(), side.path(), folder});
    }

    static SavedCaptions captions(SQLiteDatabase db) {
        return new SavedCaptions(captionFiles(db), captionChoices(db));
    }

    private static Map<String, List<CaptionDeck.Source>> captionFiles(SQLiteDatabase db) {
        Map<String, List<CaptionDeck.Source>> result = new HashMap<>();
        try (Cursor c = db.rawQuery("SELECT video, uri, name, language FROM captions", null)) {
            while (c.moveToNext())
                result.computeIfAbsent(c.getString(0), unused -> new ArrayList<>())
                        .add(
                                new CaptionDeck.Source(
                                        c.getString(1), c.getString(2), c.getString(3), true));
        }
        return result;
    }

    private static Map<String, CaptionDeck.Choice> captionChoices(SQLiteDatabase db) {
        Map<String, CaptionDeck.Choice> result = new HashMap<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT video, first, second, delay, rate, second_delay, second_rate"
                                + " FROM caption_choices",
                        null)) {
            while (c.moveToNext())
                result.put(
                        c.getString(0),
                        new CaptionDeck.Choice(
                                c.getString(1),
                                c.getString(2),
                                new Timing(c.getLong(3), rate(c.getString(4))),
                                new Timing(c.getLong(5), rate(c.getString(6)))));
        }
        return result;
    }

    private static Timing.Rate rate(String name) {
        for (Timing.Rate rate : Timing.rates()) if (rate.name().equals(name)) return rate;
        return Timing.Rate.SAME;
    }

    static void saveCaption(SQLiteDatabase db, String video, CaptionDeck.Source source) {
        db.execSQL(
                "INSERT OR REPLACE INTO captions (video, uri, name, language)"
                        + " VALUES (?, ?, ?, ?)",
                new Object[] {video, source.uri(), source.name(), source.language()});
    }

    static void saveCaptionChoice(SQLiteDatabase db, String video, CaptionDeck.Choice choice) {
        db.execSQL(
                "INSERT OR REPLACE INTO caption_choices"
                        + " (video, first, second, delay, rate, second_delay, second_rate)"
                        + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                new Object[] {
                    video,
                    choice.first(),
                    choice.second(),
                    choice.timing().delay(),
                    choice.timing().rate().name(),
                    choice.secondTiming().delay(),
                    choice.secondTiming().rate().name()
                });
    }

    static void forgetCaptions(SQLiteDatabase db, String video) {
        for (String table : List.of("captions", "caption_choices"))
            db.execSQL("DELETE FROM " + table + " WHERE video = ?", new Object[] {video});
    }

    static List<History.Entry> history(SQLiteDatabase db) {
        List<History.Entry> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, name, title, started, ended, position, duration, finished,"
                                + " watched FROM history ORDER BY id",
                        null)) {
            while (c.moveToNext())
                result.add(
                        new History.Entry(
                                c.getLong(0),
                                c.getString(1),
                                c.getString(2),
                                c.getLong(3),
                                c.getLong(4),
                                c.getLong(5),
                                c.getLong(6),
                                c.getInt(7) != 0,
                                c.getLong(8)));
        }
        return result;
    }

    static void saveEntry(SQLiteDatabase db, History.Entry entry) {
        db.execSQL(
                "INSERT OR REPLACE INTO history (id, name, title, started, ended, position,"
                        + " duration, finished, watched) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                new Object[] {
                    entry.id(),
                    entry.name(),
                    entry.title(),
                    entry.started(),
                    entry.ended(),
                    entry.position(),
                    entry.duration(),
                    entry.finished() ? 1 : 0,
                    entry.watched()
                });
    }

    static void deleteEntry(SQLiteDatabase db, long id) {
        db.execSQL("DELETE FROM history WHERE id = ?", new Object[] {id});
    }

    static void clearHistory(SQLiteDatabase db) {
        db.execSQL("DELETE FROM history");
    }
}
