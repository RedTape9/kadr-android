package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.*;
import java.time.Duration;
import java.util.*;

public class LayoutTest extends Layouts {
    public LayoutTest(String language) {
        super(language);
    }

    private LibraryActivity library() {
        return Robolectric.buildActivity(LibraryActivity.class).setup().get();
    }

    @Test
    public void primaryActionsFitOnSmallPhone() throws Exception {
        LibraryActivity library = library();
        View root = layout(library, 360, 720, "library");
        Rect open = bounds(root, library.getString(R.string.open_video));
        Rect folder = bounds(root, library.getString(R.string.add_folder));
        assertTrue(rtl() ? folder.right < open.left : open.right < folder.left);
        Rect name = bounds(root, library.getString(R.string.app_name));
        Rect settings = bounds(root, library.getString(R.string.settings));
        assertTrue(rtl() ? settings.right <= name.left : name.right <= settings.left);
        assertTrue(bounds(root, library.getString(R.string.open_link)).width() >= 48);
    }

    @Test
    public void libraryStatesFitOnNarrowPhone() throws Exception {
        LibraryActivity library = library();
        layout(library, 320, 568, "library-narrow");
        click(library, R.string.favorites);
        layout(library, 320, 568, "favorites");
        click(library, R.string.search);
        EditText search = (EditText) find(library.getWindow().getDecorView(), EditText.class);
        search.setText("x");
        layout(library, 320, 568, "search");
    }

    @Test
    public void untitledVideosAreListedInTheAppLanguage() throws Exception {
        LibraryActivity library = library();
        library.app().library.add("content://test/1", "");
        library.app().library.add("https://a.example/live", "");
        library.app().library.progress("content://test/1", 65_000, 130_000);
        library.app().library.star("content://test/1");
        click(library, R.string.all_videos);
        View root = layout(library, 360, 720, "videos");
        bounds(root, library.getString(R.string.video));
        bounds(root, library.getString(R.string.stream));
    }

    @Test
    public void viewsAndSelectionFitOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        FakeDocuments.install("Filme/A 1.mkv", "Filme/A 2.mkv", "Filme/Serien/B.mkv", "Alt/C.mkv");
        app.sync = new FolderSync(app, Runnable::run, Runnable::run);
        LibraryActivity library = library();
        app.sync.add(FakeDocuments.TREE, added -> {});
        shadowOf(Looper.getMainLooper()).idle();
        app.library.progress(FakeDocuments.uri("Filme/A 1.mkv"), 65_000, 5_400_000);
        app.library.star(FakeDocuments.uri("Filme/A 2.mkv"));
        app.library.add("content://gone/1", "Gone");
        app.files.checked(Map.of("content://gone/1", true));
        for (LibraryPreferences.View view : LibraryPreferences.View.values()) {
            app.settings.set(LibraryPreferences.VIEW, view);
            library.refresh();
            layout(library, 320, 900, "library-" + view.name().toLowerCase(Locale.ROOT));
        }
        app.settings.set(LibraryPreferences.VIEW, LibraryPreferences.View.LIST);
        library.refresh();
        ArrayList<View> names = new ArrayList<>();
        library.getWindow()
                .getDecorView()
                .findViewsWithText(names, "A 1.mkv", View.FIND_VIEWS_WITH_TEXT);
        View row = names.get(0);
        while (!row.isLongClickable()) row = (View) row.getParent();
        row.performLongClick();
        layout(library, 320, 900, "library-selection");
        click(library, R.string.remove_from_library);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-remove");
        click(library, R.string.selection_end);
        click(library, R.string.view);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-view");
        click(library, R.string.filter);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-filter");
        for (int index = 0; index < 4; index++) {
            click(library, R.string.filter);
            ShadowAlertDialog.getLatestAlertDialog()
                    .getListView()
                    .performItemClick(null, index, index);
            layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-filter-" + index);
        }
    }

    @Test
    public void titleScreensFitOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        app.library.add("content://test/1", "Dark S01E01.mkv");
        app.library.add("content://test/2", "Dark S01E02.mkv");
        app.library.add("content://test/3", "Film (1999).mkv");
        app.library.progress("content://test/1", 65_000, 3_000_000);
        app.settings.set(LibraryPreferences.VIEW, LibraryPreferences.View.POSTERS);
        layout(library(), 320, 900, "library-titles");
        for (String uri : List.of("content://test/1", "content://test/3")) {
            Titles titles = app.metadata.titles();
            Titles.Title title =
                    titles.find(titles.key(app.library.get(uri)), app.library.list("", false));
            if (uri.endsWith("3"))
                app.metadata.choose(
                        title,
                        new MediaWork(
                                new MediaWork.Ref(
                                        MediaWork.Origin.TMDB, MediaWork.Kind.MOVIE, "1"),
                                "Film",
                                "",
                                1999,
                                "Ein Film. ".repeat(12).trim(),
                                7.25,
                                List.of("Drama"),
                                List.of("A B", "C D"),
                                "",
                                "https://www.youtube.com/watch?v=abcdef",
                                1,
                                ""),
                        -1,
                        -1);
            Intent intent = new Intent().putExtra("video", uri);
            TitleActivity screen =
                    Robolectric.buildActivity(TitleActivity.class, intent).setup().get();
            layout(screen, 320, 700, "title-" + uri.charAt(uri.length() - 1));
            click(screen, R.string.more);
            layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-title-menu");
            ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 0, 0);
            layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-title-correct");
        }
    }

    @Test
    public void onlineServicesExplainThemselvesOnSmallPhone() throws Exception {
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        for (SettingsEntry service : OnlineSettings.page().children)
            for (SettingsEntry entry : service.children) {
                AlertDialog before = ShadowAlertDialog.getLatestAlertDialog();
                entry.open(screen);
                AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
                if (dialog != before)
                    layout(
                            dialog,
                            "dialog-" + screen.getResources().getResourceEntryName(entry.title));
            }
    }

    @Test
    public void historyFitsOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        HistoryActivity screen =
                Robolectric.buildActivity(HistoryActivity.class).setup().get();
        layout(screen, 320, 568, "history-empty");
        app.library.add("content://test/1", "Dark S01E01.mkv");
        app.library.add("content://test/2", "Film (1999).mkv");
        app.library.progress("content://test/1", 65_000, 3_000_000);
        app.library.progress("content://test/2", 3_000_000, 3_000_000);
        screen = Robolectric.buildActivity(HistoryActivity.class).setup().get();
        layout(screen, 320, 568, "history");
        app.settings.set(HistoryPreferences.INCOGNITO, true);
        layout(library(), 320, 700, "library-incognito");
    }

    @Test
    public void backupDialogsFitOnSmallPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        app.library.add("https://h.example/a?token=1", "A");
        app.settings.set(Preferences.SKIP, 45);
        Uri file = Uri.parse("content://files/backup.json");
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        screen.backups.save();
        shadowOf(screen)
                .receiveResult(
                        shadowOf(screen).getNextStartedActivity(),
                        Activity.RESULT_OK,
                        new Intent().setData(file));
        Views.until(() -> Views.dialog() != null);
        layout(Views.dialog(), "dialog-backup-secrets");
        String text = Backup.collect(Backups.parts(app, new IptvArchive.Content(Map.of(), null)), 0).write("langes Passwort".toCharArray());
        shadowOf(app.getContentResolver())
                .registerInputStream(file, new ByteArrayInputStream(text.getBytes("UTF-8")));
        AlertDialog before = Views.dialog();
        screen.backups.open();
        shadowOf(screen)
                .receiveResult(
                        shadowOf(screen).getNextStartedActivity(),
                        Activity.RESULT_OK,
                        new Intent().setData(file));
        Views.until(() -> Views.dialog() != before);
        layout(Views.dialog(), "dialog-backup-locked");
        Views.press(AlertDialog.BUTTON_NEUTRAL);
        layout(Views.dialog(), "dialog-backup-preview");
        Views.press(AlertDialog.BUTTON_POSITIVE);
        layout(Views.dialog(), "dialog-backup-restored");
    }

    @Test
    public void playlistScreenFitsOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        app.library.add("content://test/1", "A 1");
        app.library.add("content://test/2", "A 2");
        app.playlists.put("X", List.of("content://test/1", "content://test/2"));
        app.smart.put("Y", Filter.NONE.with(Filter.Length.UNDER_30).withFavorites(true));
        for (String name : List.of("X", "Y")) {
            Intent intent = new Intent().putExtra("name", name);
            PlaylistActivity screen =
                    Robolectric.buildActivity(PlaylistActivity.class, intent).setup().get();
            layout(screen, 360, 568, "playlist-" + name);
            click(screen, R.string.more);
            layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-playlist-menu-" + name);
        }
        LibraryActivity library = library();
        click(library, R.string.playlists);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-playlists-filled");
    }

    @Test
    public void dialogsFitOnSmallPhone() throws Exception {
        LibraryActivity library = library();
        click(library, R.string.sort_order);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-sort");
        click(library, R.string.open_link);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-link");
        click(library, R.string.playlists);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-playlists");
        library.app().library.add("content://test/1", "");
        library.app().playlists.add("A", "content://test/1");
        LibraryActivity filled = library();
        click(filled, R.string.playlists);
        AlertDialog names = ShadowAlertDialog.getLatestAlertDialog();
        names.getListView().performItemClick(null, 0, 0);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-playlist");
    }

    @Test
    public void timelineDoesNotCoverPlayInLandscape() throws Exception {
        PlayerActivity player = player();
        View root = layout(player, 600, 270, "player");
        assertTrue(
                bounds(root, player.getString(R.string.pause)).bottom
                        <= bounds(root, player.getString(R.string.position)).top);
    }

    @Test
    public void playerMessagesFitOnNarrowPhone() throws Exception {
        PlayerActivity player = player();
        for (int id :
                List.of(
                        R.string.loop_from,
                        R.string.background_off,
                        R.string.sleep_timer_off,
                        R.string.brightness_level)) {
            player.message(player.getString(id, "1:00:00"));
            layout(player, 320, 568, "message-" + player.getResources().getResourceEntryName(id));
        }
    }

    @Test
    public void interruptedStreamsAreExplainedOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        FakeVideoEngine[] engine = new FakeVideoEngine[1];
        app.engines = (context, listener) -> engine[0] = new FakeVideoEngine(listener);
        app.queue = List.of("rtsp://a.example/1", "rtsp://a.example/2");
        PlaybackService service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        Intent input = new Intent().setData(Uri.parse(app.queue.get(0)));
        PlayerActivity player =
                Robolectric.buildActivity(PlayerActivity.class, input).setup().get();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        engine[0].length = 0;
        engine[0].advance(100);

        engine[0].fail(Failure.NETWORK);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        View root = layout(player, 320, 568, "reconnecting");
        String status = player.getString(R.string.reconnecting, 1, Reconnect.ATTEMPTS);
        assertTrue(
                bounds(root, status).bottom <= bounds(root, player.getString(R.string.pause)).top);
        root = layout(player, 600, 270, "reconnecting-landscape");
        assertTrue(
                bounds(root, status).bottom <= bounds(root, player.getString(R.string.pause)).top);

        for (Failure cause : Failure.values()) {
            service.session.reconnect(0, 1000);
            service.session.select(app.queue.get(0));
            engine[0].fail(Failure.NETWORK);
            service.session.diagnosed(app.queue.get(0), cause);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
            layout(player, 600, 270, "failure-landscape-" + cause);
            root = layout(player, 320, 568, "failure-" + cause);
            assertTrue(bounds(root, player.getString(R.string.retry)).height() >= 48);
        }
        int loads = engine[0].loaded.size();
        click(player, R.string.retry);
        assertEquals(loads + 1, engine[0].loaded.size());
    }

    @Test
    public void accessibilityClickTogglesPlaybackControls() throws Exception {
        PlayerActivity player = player();
        String pause = player.getString(R.string.pause);
        View root = layout(player, 360, 720, "portrait");
        assertTrue(root.performClick());
        ArrayList<View> buttons = new ArrayList<>();
        root.findViewsWithText(buttons, pause, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertTrue(buttons.isEmpty() || !buttons.get(0).isShown());
        root.performClick();
        assertTrue(bounds(root, pause).width() >= 48);
    }

    @Test
    public void timeRunsFromLeftToRightInEveryLanguage() throws Exception {
        PlayerActivity player = player();
        View root = layout(player, 360, 720, "player-portrait");
        var resources = player.getResources();
        int[] order = {
            bounds(root, player.getString(R.string.previous)).left,
            bounds(root, resources.getQuantityString(R.plurals.skip_back, 10, 10)).left,
            bounds(root, player.getString(R.string.pause)).left,
            bounds(root, resources.getQuantityString(R.plurals.skip_forward, 10, 10)).left,
            bounds(root, player.getString(R.string.next)).left
        };
        for (int i = 1; i < order.length; i++) assertTrue(order[i - 1] < order[i]);
        SeekBar timeline = (SeekBar) find(root, SeekBar.class);
        assertEquals(View.LAYOUT_DIRECTION_LTR, timeline.getLayoutDirection());
        assertEquals(
                rtl() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR,
                root.getLayoutDirection());
        Rect back = bounds(root, player.getString(R.string.back));
        assertTrue(rtl() ? back.left > 180 : back.right < 180);
    }

    @Test
    public void everySettingsPageFitsOnNarrowPhone() throws Exception {
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        layout(screen, 320, 1000, "settings");
        for (SettingsEntry area : SettingsCatalog.root().children) {
            String name = screen.getResources().getResourceEntryName(area.title);
            screen.enter(area);
            layout(screen, 320, 1000, "settings-" + name);
            for (SettingsEntry entry : area.children) {
                String detail = screen.getResources().getResourceEntryName(entry.title);
                if (!entry.children.isEmpty()) {
                    screen.enter(entry);
                    layout(screen, 320, 1000, "settings-" + detail);
                    screen.onBackPressed();
                } else if (entry.opens() && entry.checked(screen) == null) {
                    entry.open(screen);
                    layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-" + detail);
                }
            }
            screen.onBackPressed();
        }
    }

    @Test
    public void captionMenusFitOnNarrowPhone() throws Exception {
        Kadr app = (Kadr) RuntimeEnvironment.getApplication();
        FakeVideoEngine[] engine = new FakeVideoEngine[1];
        app.engines = (context, listener) -> engine[0] = new FakeVideoEngine(listener);
        PlaybackService service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        PlayerActivity player = player();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        engine[0].advance(100);
        CaptionDeck.Source file =
                CaptionFiles.borrow(
                        app,
                        "a.srt",
                        "",
                        "1\n00:00:00,000 --> 00:00:50,000\nHallo <i>Welt</i>\nQuäntchen".getBytes("UTF-8"));
        service.captions.add(service.captions.video(), file);
        service.captions.choose(CaptionDeck.SECOND, file);
        Views.until(() -> !service.captions.now(CaptionDeck.FIRST).isEmpty());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        layout(player, 600, 270, "captions");
        click(player, R.string.subtitles);
        layout(ShadowAlertDialog.getLatestAlertDialog(), "dialog-captions");
        new CaptionSync(player).show();
        ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 0, 0);
        layout(player, 320, 568, "captions-sync");
        layout(player, 600, 270, "captions-sync-landscape");
        app.settings.set(CaptionStyle.BACKGROUND, 60);
        app.settings.set(CaptionStyle.COLOR, 0xffff00);
        new CaptionStyles(player, null).show();
        for (int[] size : new int[][] {{320, 568}, {600, 270}}) {
            layout(player, size[0], size[1], "captions-style-" + size[0]);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
            layout(player, size[0], size[1], "captions-style-" + size[0]);
        }
    }

    private PlayerActivity player() {
        Intent input = new Intent().setData(Uri.parse("content://test/film.mkv"));
        return Robolectric.buildActivity(PlayerActivity.class, input).setup().get();
    }
}
