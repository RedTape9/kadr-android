package dev.kadr;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.media.tv.TvContract.WatchNextPrograms;
import android.net.Uri;
import android.os.Bundle;

import java.util.*;
import java.util.concurrent.ExecutorService;

/** Keeps the row "Continue watching" on the home screen of a TV up to date. */
final class HomeRow implements Application.ActivityLifecycleCallbacks, Library.Listener {
    static final String WATCH = "dev.kadr.WATCH", ID = "id";
    private static final int MOST = 10;
    private static final String[] COLUMNS = {
        WatchNextPrograms._ID,
        WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
        WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
        WatchNextPrograms.COLUMN_BROWSABLE
    };
    private final Kadr app;
    /** Not final for tests, which want the result at once. */
    ExecutorService worker;

    /**
     * @param position when it was put on the home screen
     * @param wanted false if the user has removed it there
     */
    private record Row(long id, long position, boolean wanted) {}

    HomeRow(Kadr app, ExecutorService worker) {
        this.app = app;
        this.worker = worker;
        app.settings.listen(this::update);
    }

    /** Whoever locks the app does not want its titles to be seen without the PIN either. */
    private boolean allowed() {
        return app.settings.get(TvPreferences.HOME)
                && !app.settings.get(LockPreferences.APP)
                && app.privacy.videos.ready()
                && app.iptv.parental.profile() != null;
    }

    /** The home screen is seen without the PIN, so having entered it makes no difference. */
    private boolean secret(String uri) {
        return app.privacy.secret(uri) || app.iptv.parental.protects(uri);
    }

    void update() {
        if (app.library == null || !app.library.ready() || !Tv.is(app)) return;
        List<WatchNext.Item> items =
                allowed()
                        ? WatchNext.of(app.library.list("", false), this::secret, MOST)
                        : List.of();
        String untitled = app.getString(R.string.video);
        worker.execute(
                () -> {
                    try {
                        write(items, untitled);
                    } catch (RuntimeException unsupported) {
                        // Not every TV has such a home screen.
                    }
                });
    }

    private void write(List<WatchNext.Item> items, String untitled) {
        ContentResolver home = app.getContentResolver();
        Map<String, Row> known = read(home);
        for (WatchNext.Item item : items) {
            Row row = known.remove(item.id());
            if (row != null && row.position() == item.position()) continue;
            ContentValues values = values(item, untitled);
            if (row != null && row.wanted())
                home.update(place(row.id()), values, null, null);
            else {
                // It only comes back after it was watched again.
                if (row != null) home.delete(place(row.id()), null, null);
                home.insert(WatchNextPrograms.CONTENT_URI, values);
            }
        }
        for (Row row : known.values()) home.delete(place(row.id()), null, null);
    }

    private static Uri place(long id) {
        return TvContract.buildWatchNextProgramUri(id);
    }

    private static Map<String, Row> read(ContentResolver home) {
        Map<String, Row> rows = new HashMap<>();
        try (Cursor c = home.query(WatchNextPrograms.CONTENT_URI, COLUMNS, null, null, null)) {
            while (c != null && c.moveToNext())
                rows.put("" + c.getString(1), new Row(c.getLong(0), c.getLong(2), c.getInt(3) != 0));
        }
        return rows;
    }

    private ContentValues values(WatchNext.Item item, String untitled) {
        Intent open =
                new Intent(WATCH).setClass(app, OpenActivity.class).putExtra(ID, item.id());
        Uri banner =
                new Uri.Builder()
                        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
                        .authority(app.getPackageName())
                        .path("drawable/banner")
                        .build();
        ContentValues values = new ContentValues();
        values.put(WatchNextPrograms.COLUMN_TYPE, WatchNextPrograms.TYPE_MOVIE);
        values.put(
                WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
                WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE);
        values.put(WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID, item.id());
        values.put(
                WatchNextPrograms.COLUMN_TITLE, item.title().isEmpty() ? untitled : item.title());
        values.put(
                WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, (int) item.position());
        values.put(WatchNextPrograms.COLUMN_DURATION_MILLIS, (int) item.duration());
        values.put(
                WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
                System.currentTimeMillis());
        values.put(WatchNextPrograms.COLUMN_POSTER_ART_URI, banner.toString());
        values.put(WatchNextPrograms.COLUMN_INTENT_URI, open.toUri(Intent.URI_INTENT_SCHEME));
        return values;
    }

    /** Plays what was chosen on the home screen. */
    static void open(OpenActivity screen) {
        String id = screen.getIntent().getStringExtra(ID);
        Library library = screen.app().library;
        library.whenReady(
                () -> {
                    String uri = id == null ? null : WatchNext.find(library.list("", false), id);
                    if (uri == null) screen.toast(R.string.open_unsupported);
                    else screen.play(uri, List.of(uri));
                    screen.finish();
                });
    }

    @Override
    public void onActivityStopped(Activity activity) {
        update();
    }

    @Override
    public void removed(String uri) {
        update();
    }

    @Override
    public void added(Collection<String> uris) {}

    @Override
    public void finished(String uri) {}

    @Override
    public void onActivityCreated(Activity activity, Bundle state) {}

    @Override
    public void onActivityStarted(Activity activity) {}

    @Override
    public void onActivityResumed(Activity activity) {}

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    @Override
    public void onActivityDestroyed(Activity activity) {}
}
