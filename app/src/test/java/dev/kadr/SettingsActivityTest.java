package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en")
public class SettingsActivityTest {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private ActivityController<SettingsActivity> controller;
    private SettingsActivity screen;

    @Before
    public void open() {
        Startup.finish(app);
        controller = Robolectric.buildActivity(SettingsActivity.class).setup();
        screen = controller.get();
    }

    private static void collect(View view, List<TextView> texts) {
        if (!view.isShown()) return;
        if (view instanceof TextView text) texts.add(text);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), texts);
    }

    private List<String> shown() {
        List<TextView> texts = new ArrayList<>();
        collect(screen.getWindow().getDecorView(), texts);
        return texts.stream().map(text -> text.getText().toString()).toList();
    }

    private View row(int title) {
        List<TextView> texts = new ArrayList<>();
        collect(screen.getWindow().getDecorView(), texts);
        for (TextView text : texts)
            if (text.getText().toString().equals(screen.getString(title)))
                for (View v = text; v.getParent() instanceof View parent; v = parent)
                    if (parent.hasOnClickListeners()) return parent;
        throw new AssertionError(screen.getString(title) + " not in " + shown());
    }

    private void tap(int... titles) {
        for (int title : titles) assertTrue(row(title).performClick());
    }

    private void search(String query) {
        ((EditText) screen.findViewById(R.id.settings_search)).setText(query);
    }

    private static AlertDialog dialog() {
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private static void confirm() {
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(android.os.Looper.getMainLooper()).idle();
    }

    @Test
    public void libraryOpensTheSettings() {
        LibraryActivity library = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        ArrayList<View> buttons = new ArrayList<>();
        library.getWindow()
                .getDecorView()
                .findViewsWithText(
                        buttons,
                        library.getString(R.string.settings),
                        View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        buttons.get(0).performClick();
        assertEquals(
                SettingsActivity.class.getName(),
                shadowOf(library).getNextStartedActivity().getComponent().getClassName());
    }

    @Test
    public void everyAreaHasContentAndUniqueTitles() {
        Deque<SettingsEntry> pages = new ArrayDeque<>(List.of(SettingsCatalog.root()));
        while (!pages.isEmpty()) {
            SettingsEntry page = pages.pop();
            assertFalse(screen.getString(page.title), page.children.isEmpty());
            Set<Integer> titles = new HashSet<>();
            for (SettingsEntry entry : page.children) {
                assertTrue(screen.getString(entry.title), titles.add(entry.title));
                if (!entry.children.isEmpty()) pages.push(entry);
            }
        }
    }

    @Test
    public void skipLengthIsSetWithinItsLimits() {
        tap(R.string.playback, R.string.skip_length);
        ViewGroup box = (ViewGroup) find(dialog().getWindow().getDecorView(), SeekBar.class).getParent();
        SeekBar bar = (SeekBar) find(box, SeekBar.class);
        TextView value = (TextView) find(box, TextView.class);
        assertEquals("10 seconds", value.getText().toString());
        bar.setProgress(bar.getMax());
        assertEquals("60 seconds", value.getText().toString());
        assertEquals(10, (int) app.settings.get(Preferences.SKIP));
        confirm();
        assertEquals(60, (int) app.settings.get(Preferences.SKIP));
        assertTrue(shown().contains("60 seconds"));
    }

    private static View find(View view, Class<?> type) {
        if (type.isInstance(view)) return view;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), type);
                if (result != null) return result;
            }
        return null;
    }

    @Test
    public void choicesAndSwitchesAreStored() {
        tap(R.string.playback, R.string.scale_default);
        dialog().getListView().performItemClick(null, Preferences.SCALE.options().indexOf(Aspect.RATIO_235_1), 0);
        assertEquals(Aspect.RATIO_235_1, app.settings.get(Preferences.SCALE));
        assertTrue(shown().contains("2.35∶1"));
        tap(R.string.decoder);
        dialog().getListView().performItemClick(null, Decoder.SOFTWARE.ordinal(), 0);
        assertFalse(app.settings.get(Preferences.HARDWARE));
        assertTrue(((Switch) find(row(R.string.remember), Switch.class)).isChecked());
        tap(R.string.remember);
        assertFalse(app.settings.get(Preferences.REMEMBER));
        assertFalse(((Switch) find(row(R.string.remember), Switch.class)).isChecked());
        assertFalse(new Settings(new PreferenceStore(app)).get(Preferences.REMEMBER));
    }

    @Test
    public void searchFindsRowsOfEveryAreaAndOpensThem() {
        search("double tap");
        assertTrue(shown().toString(), shown().contains("Skip length"));
        search("remember per");
        assertEquals(1, shown().stream().filter("Remember per video"::equals).count());
        assertFalse(shown().contains("Skip length"));
        assertTrue(shown().contains("Playback"));
        tap(R.string.remember);
        assertFalse(app.settings.get(Preferences.REMEMBER));
        search("license libvlc");
        tap(R.string.license_vlc);
        String text = shadowOf(dialog()).getMessage().toString();
        assertTrue(text, text.contains("GNU LESSER GENERAL PUBLIC LICENSE"));
        search("zzz");
        assertTrue(shown().contains("No settings found"));
        screen.onBackPressed();
        assertTrue(shown().contains("General"));
        assertFalse(screen.isFinishing());
    }

    @Test
    public void backLeavesPageByPageAndRotationKeepsThePage() {
        tap(R.string.settings_about, R.string.licenses);
        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        screen = Robolectric.buildActivity(SettingsActivity.class).setup(state).get();
        assertTrue(shown().contains("LibVLC for Android"));
        screen.onBackPressed();
        assertTrue(shown().contains(UpdateNotice.installed(app)));
        screen.onBackPressed();
        assertTrue(shown().contains("General"));
        screen.onBackPressed();
        assertTrue(screen.isFinishing());
    }

    @Test
    public void resetAsksFirstAndKeepsWhatVideosRemember() {
        app.settings.set(Preferences.SKIP, 30);
        app.settings.set(Preferences.BACKGROUND, true);
        app.library.add("a", "A");
        VideoChoices fast = new VideoChoices(null, null, 0, 0, null, 2f);
        app.remembered.put("a", fast);
        tap(R.string.settings_general, R.string.settings_reset);
        assertEquals(30, (int) app.settings.get(Preferences.SKIP));
        confirm();
        assertEquals(10, (int) app.settings.get(Preferences.SKIP));
        assertFalse(app.settings.get(Preferences.BACKGROUND));
        assertEquals(fast, app.remembered.get("a"));
        screen.onBackPressed();
        tap(R.string.playback, R.string.remember_clear);
        confirm();
        assertEquals(VideoChoices.NONE, app.remembered.get("a"));
    }

    @Test
    public void textEntriesAreEdited() {
        Setting<String> name = Setting.text("name", "x", 10);
        screen.enter(
                SettingsEntry.page(
                        R.string.playlists,
                        SettingsEntry.text(R.string.playlist_name, 0, name)));
        assertTrue(shown().contains("x"));
        tap(R.string.playlist_name);
        ((EditText) find(dialog().getWindow().getDecorView(), EditText.class)).setText(" abc ");
        confirm();
        assertEquals("abc", app.settings.get(name));
        assertTrue(shown().contains("abc"));
    }

    @Test
    public void librarySortingIsRemembered() {
        app.library.add("content://b", "B");
        app.library.add("content://a", "A");
        app.library.add("content://c", "C");
        app.settings.set(Preferences.SORT, Sort.TITLE);
        LibraryActivity library = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        RecyclerView list = (RecyclerView) find(library.getWindow().getDecorView(), RecyclerView.class);
        LibraryAdapter rows = (LibraryAdapter) list.getAdapter();
        int first = rows.getItemCount() - 3; // below the shelves
        assertEquals("A", ((Video) rows.item(first)).title());
        assertEquals("C", ((Video) rows.item(first + 2)).title());
    }
}
