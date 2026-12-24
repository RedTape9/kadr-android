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
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.io.*;
import java.time.Duration;
import java.util.*;

@RunWith(ParameterizedRobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w360dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LayoutTest {
    private final String language;

    public LayoutTest(String language) {
        this.language = language;
    }

    @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
    public static List<Object[]> languages() {
        return Preferences.LANGUAGE.options().stream()
                .filter(tag -> !tag.isEmpty())
                .map(tag -> new Object[] {tag})
                .toList();
    }

    @Before
    public void prepare() {
        RuntimeEnvironment.setQualifiers("+" + language);
        Startup.finish(RuntimeEnvironment.getApplication());
    }

    private View layout(Activity activity, int w, int h, String name) throws Exception {
        View v = ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        v.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        return draw(v, name);
    }

    private View layout(AlertDialog dialog, String name) throws Exception {
        View v = dialog.getWindow().getDecorView();
        // The window does this when it is shown on a device.
        v.setLayoutDirection(
                dialog.getContext().getResources().getConfiguration().getLayoutDirection());
        v.measure(
                View.MeasureSpec.makeMeasureSpec(328, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.AT_MOST));
        return draw(v, name);
    }

    private View draw(View v, String name) throws Exception {
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        v.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(0xff101314);
        // Scrolls single-line fields to their start, as on a device.
        v.getViewTreeObserver().dispatchOnPreDraw();
        v.draw(canvas);
        File out = new File("build/screens");
        out.mkdirs();
        try (FileOutputStream file =
                new FileOutputStream(new File(out, name + "-" + language + ".png"))) {
            assertTrue(bmp.compress(Bitmap.CompressFormat.PNG, 100, file));
        }
        assertTextFits(v);
        return v;
    }

    private void assertTextFits(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) assertTextFits(group.getChildAt(i));
        if (!(view instanceof TextView text) || text.getText().length() == 0) return;
        String label = language + ": " + text.getText();
        var lines = text.getLayout();
        assertNotNull(label, lines);
        int width = text.getWidth() - text.getTotalPaddingLeft() - text.getTotalPaddingRight();
        int height = text.getHeight() - text.getTotalPaddingTop() - text.getTotalPaddingBottom();
        assertTrue(label + " is too tall", lines.getHeight() <= height);
        for (int i = 0; i < lines.getLineCount(); i++) {
            assertEquals(label + " is shortened", 0, lines.getEllipsisCount(i));
            assertTrue(label + " is too wide", lines.getLineMax(i) <= width + 1);
            int end = lines.getLineEnd(i);
            assertTrue(
                    label + " breaks inside a word",
                    end == text.length()
                            || !Character.isLetterOrDigit(text.getText().charAt(end - 1))
                            || !Character.isLetterOrDigit(text.getText().charAt(end)));
        }
    }

    private Rect bounds(View root, String label) {
        ArrayList<View> views = new ArrayList<>();
        root.findViewsWithText(
                views, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        views.removeIf(v -> !label.contentEquals(name(v)));
        assertFalse(label, views.isEmpty());
        Rect area = new Rect();
        assertTrue(label, views.get(0).getGlobalVisibleRect(area));
        return area;
    }

    private CharSequence name(View view) {
        if (view.getContentDescription() != null) return view.getContentDescription();
        return ((TextView) view).getText();
    }

    private void click(Activity activity, int label) {
        ArrayList<View> views = new ArrayList<>();
        activity.getWindow()
                .getDecorView()
                .findViewsWithText(
                        views,
                        activity.getString(label),
                        View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION | View.FIND_VIEWS_WITH_TEXT);
        views.get(0).performClick();
    }

    private boolean rtl() {
        return language.equals("ar");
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

    private View find(View view, Class<?> type) {
        if (type.isInstance(view)) return view;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), type);
                if (result != null) return result;
            }
        return null;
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
        layout(Views.dialog(), "dialog-backup-secrets");
        String text = Backup.collect(Backups.parts(app), 0).write("langes Passwort".toCharArray());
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

    private PlayerActivity player() {
        Intent input = new Intent().setData(Uri.parse("content://test/film.mkv"));
        return Robolectric.buildActivity(PlayerActivity.class, input).setup().get();
    }
}
