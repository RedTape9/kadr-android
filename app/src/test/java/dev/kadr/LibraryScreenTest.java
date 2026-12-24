package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.*;
import android.view.*;
import android.widget.TextView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

/** Folders, views, filters and selection as they are used on the screen. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w400dp-h1200dp")
public class LibraryScreenTest {
    private static final String A = FakeDocuments.uri("Filme/A.mkv"),
            B = FakeDocuments.uri("Filme/Serie/B.mkv"),
            C = FakeDocuments.uri("Filme/Serie/Staffel 1/C.mkv");
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private final FakeDocuments documents =
            FakeDocuments.install(
                    "Filme/A.mkv",
                    "Filme/Serie/B.mkv",
                    "Filme/Serie/Staffel 1/C.mkv",
                    "Filme/notes.txt");
    private ActivityController<LibraryActivity> controller;
    private LibraryActivity screen;

    @Before
    public void start() {
        Startup.finish(app);
        app.sync = new FolderSync(app, Runnable::run, Runnable::run);
        app.settings.set(Preferences.SORT, Sort.TITLE);
        open(null);
        app.sync.add(FakeDocuments.TREE, added -> {});
        idle();
    }

    private void open(Bundle state) {
        controller = Robolectric.buildActivity(LibraryActivity.class);
        if (state == null) controller.setup();
        else controller.setup(state);
        screen = controller.get();
        idle();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void collect(View view, List<View> found, String label) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (label.contentEquals(
                view.getContentDescription() != null
                        ? view.getContentDescription()
                        : view instanceof TextView text ? text.getText() : "")) found.add(view);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++)
                collect(group.getChildAt(i), found, label);
    }

    private List<View> views(String label) {
        idle();
        List<View> found = new ArrayList<>();
        collect(screen.getWindow().getDecorView(), found, label);
        return found;
    }

    private boolean shows(String label) {
        return !views(label).isEmpty();
    }

    /** The last one, because the shelves are above the list. */
    private View row(String label) {
        List<View> found = views(label);
        assertFalse(label, found.isEmpty());
        View view = found.get(found.size() - 1);
        while (!view.hasOnClickListeners()) view = (View) view.getParent();
        return view;
    }

    private void tap(int label) {
        row(screen.getString(label)).performClick();
        idle();
    }

    private void choose(int row) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        dialog.getListView().performItemClick(null, row, row);
        idle();
    }

    private void view(LibraryPreferences.View view) {
        app.settings.set(LibraryPreferences.VIEW, view);
        screen.refresh();
    }

    @Test
    public void foldersAreBrowsedAndLeftWithBack() {
        tap(R.string.view);
        choose(2);
        assertTrue(shows("3 videos"));
        row("Filme").performClick();
        assertTrue(shows("A.mkv"));
        row("Serie").performClick();
        assertTrue(shows("B.mkv"));
        assertFalse(shows("A.mkv"));
        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        open(state);
        row("Staffel 1").performClick();
        assertTrue(shows("C.mkv"));
        row(screen.getString(R.string.folder_up)).performClick();
        assertTrue(shows("B.mkv"));
        screen.onBackPressed();
        assertTrue(shows("A.mkv"));
        screen.onBackPressed();
        assertTrue(shows("Filme"));
        assertFalse(screen.isFinishing());
    }

    @Test
    public void deletedFileIsMarkedAndNotPlayed() {
        documents.files.remove("Filme/A.mkv");
        app.sync.refresh();
        assertTrue(shows("Not found"));
        row("A.mkv").performClick();
        assertNull(shadowOf(screen).getNextStartedActivity());
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        row("B.mkv").performClick();
        assertEquals(List.of(B, C), app.queue);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle();
        assertNull(app.library.get(A));
    }

    @Test
    public void newFilesAppearAndUnreadableSubfoldersKeepTheirVideos() {
        documents.files.add("Filme/D.mkv");
        documents.broken.add("Filme/Serie/Staffel 1");
        app.sync.refresh();
        idle();
        assertTrue(shows("D.mkv"));
        assertFalse(app.files.get(C).missing());
        documents.broken.add("Filme");
        app.sync.refresh();
        idle();
        assertTrue(app.files.get(C).missing());
        documents.broken.clear();
        app.sync.refresh();
        idle();
        assertFalse(app.files.get(C).missing());
    }

    @Test
    public void filterNarrowsDownAndCanBeReset() {
        app.library.progress(B, 1000, 100_000);
        tap(R.string.filter);
        choose(0);
        choose(2);
        assertTrue(shows("B.mkv"));
        assertFalse(shows("A.mkv"));
        assertTrue(shows("Filter, active"));
        ShadowAlertDialog.getLatestAlertDialog()
                .getButton(AlertDialog.BUTTON_NEGATIVE)
                .performClick();
        assertTrue(shows("A.mkv"));
        assertTrue(shows("Continue watching"));
    }

    @Test
    public void severalVideosAreStarredAddedAndRemoved() {
        row("A.mkv").performLongClick();
        assertTrue(shows("1 selected"));
        row("B.mkv").performClick();
        assertTrue(shows("2 selected"));
        views(screen.getString(R.string.favorite_add)).get(0).performClick();
        assertTrue(app.library.get(A).favorite() && app.library.get(B).favorite());
        app.playlists.add("X", C);
        row("A.mkv").performLongClick();
        tap(R.string.select_all);
        tap(R.string.playlist_add);
        choose(1);
        assertEquals(List.of(C, A, B), app.playlists.items("X"));
        assertFalse(shows("3 selected"));
        row("A.mkv").performLongClick();
        screen.onBackPressed();
        assertFalse(screen.isFinishing());
        row("A.mkv").performLongClick();
        tap(R.string.remove_from_library);
        ShadowAlertDialog.getLatestAlertDialog()
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .performClick();
        idle();
        assertNull(app.library.get(A));
        app.sync.refresh();
        idle();
        assertNull(app.library.get(A));
    }

    @Test
    public void gridShowsTheSameVideos() {
        view(LibraryPreferences.View.GRID);
        assertTrue(shows("A.mkv") && shows("B.mkv") && shows("C.mkv"));
        row("C.mkv").performClick();
        Intent player = shadowOf(screen).getNextStartedActivity();
        assertEquals(C, player.getDataString());
        assertEquals(List.of(A, B, C), app.queue);
    }

    @Test
    public void folderIsRemovedWithItsVideos() {
        app.library.add("content://other/x", "X");
        view(LibraryPreferences.View.FOLDERS);
        row("Filme").performLongClick();
        ShadowAlertDialog.getLatestAlertDialog()
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .performClick();
        idle();
        assertFalse(shows("Filme"));
        assertEquals(1, app.library.list("", false).size());
        app.sync.refresh();
        idle();
        assertEquals(1, app.library.list("", false).size());
    }

    @Test
    @Config(qualifiers = "en-w800dp-h360dp-land")
    public void navigationStandsBesideTheContentInLandscape() {
        View settings = views("Settings").get(0), open = views("Open video").get(0);
        int[] bar = new int[2], content = new int[2];
        settings.getLocationInWindow(bar);
        open.getLocationInWindow(content);
        assertTrue(bar[0] + settings.getWidth() <= content[0]);
        settings.performClick();
        assertEquals(
                SettingsActivity.class.getName(),
                shadowOf(screen).getNextStartedActivity().getComponent().getClassName());
    }
}
