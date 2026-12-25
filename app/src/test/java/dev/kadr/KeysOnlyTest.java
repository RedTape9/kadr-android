package dev.kadr;

import static android.view.KeyEvent.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

/** Everything here is done with key events. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w960dp-h540dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeysOnlyTest {
    private static final String A = "https://test.example/a.mkv", B = "https://test.example/b.mkv";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();

    @Before
    public void load() {
        Startup.finish(app);
        Remote.pickUp();
    }

    private <T extends Activity> T start(Class<T> type) {
        return Robolectric.buildActivity(type).setup().visible().get();
    }

    private static AlertDialog dialog() {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog != null && dialog.isShowing());
        return dialog;
    }

    @Test
    public void theLibraryOpensVideosAndDialogs() {
        app.library.add(A, "Alpha");
        app.library.add(B, "Beta");
        LibraryActivity screen = start(LibraryActivity.class);
        Remote remote = new Remote(screen);
        remote.open(R.string.sort_order);
        remote.open(Texts.sort(screen, Sort.TITLE));
        assertEquals(Sort.TITLE, app.settings.get(Preferences.SORT));
        remote.reach("Beta").press(KEYCODE_DPAD_CENTER);
        assertEquals(B, shadowOf(screen).getNextStartedActivity().getDataString());
    }

    @Test
    public void theMenuKeyStandsForALongPress() {
        app.library.add(A, "Alpha");
        LibraryActivity screen = start(LibraryActivity.class);
        Remote r = new Remote(screen).reach("Alpha");
        r.press(KEYCODE_MENU);
        r.open(R.string.remove_from_library);
        dialog();
    }

    @Test
    public void aStarKeepsTheFocusOnItsRow() {
        app.library.add(A, "Alpha");
        app.library.add(B, "Beta");
        app.library.add("https://test.example/c.mkv", "Gamma");
        app.settings.set(Preferences.SORT, Sort.TITLE);
        LibraryActivity screen = start(LibraryActivity.class);
        Remote remote = new Remote(screen);
        // Below the shelf, where the same videos have no heart beside them.
        remote.reach("Beta");
        while (!Remote.says(remote.marked(), app.getString(R.string.favorite_add))
                || !Remote.says(remote.marked(), "Beta")) remote.press(KEYCODE_DPAD_DOWN);
        remote.press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER);
        assertTrue(app.library.get(B).favorite());
        assertTrue(remote.on(app.getString(R.string.favorite_remove)));
        remote.press(KEYCODE_DPAD_LEFT);
        assertTrue(Remote.says(remote.marked(), "Beta"));
    }

    @Test
    public void theHistoryIsOpenedAndCleared() {
        app.library.add(A, "Alpha");
        app.library.add(B, "Beta");
        app.library.progress(A, 60_000, 600_000);
        app.library.progress(B, 60_000, 600_000);
        HistoryActivity screen = start(HistoryActivity.class);
        Remote remote = new Remote(screen);
        remote.open(R.string.incognito);
        assertTrue(app.settings.get(HistoryPreferences.INCOGNITO));
        remote.open("Alpha");
        assertEquals(A, shadowOf(screen).getNextStartedActivity().getDataString());
        remote.open(screen.getString(R.string.history_remove) + ": Alpha");
        assertEquals(1, app.history.entries().size());
        remote.open(R.string.history_clear);
        dialog();
        remote.open(R.string.remove);
        assertEquals(0, app.history.entries().size());
    }

    @Test
    public void episodesOfASeriesAreReached() {
        for (int i = 1; i <= 12; i++)
            app.library.add("https://test.example/" + i + ".mkv", "Dark S01E" + (i + 10) + ".mkv");
        WorkActivity screen =
                Robolectric.buildActivity(
                                WorkActivity.class,
                                new android.content.Intent()
                                        .putExtra("video", "https://test.example/1.mkv"))
                        .setup()
                        .visible()
                        .get();
        Remote remote = new Remote(screen);
        Titles titles = app.metadata.titles();
        Titles.Title title =
                titles.find(
                        titles.key(app.library.get("https://test.example/1.mkv")),
                        app.library.list("", false));
        assertEquals(12, title.parts().size());
        remote.open(TitleTexts.episode(screen, title.parts().get(11)));
        assertEquals(
                "https://test.example/12.mkv",
                shadowOf(screen).getNextStartedActivity().getDataString());
    }

    @Test
    public void settingsAreChanged() {
        SettingsActivity screen = start(SettingsActivity.class);
        Remote remote = new Remote(screen);
        remote.open(R.string.playback).open(R.string.mini_player);
        assertFalse(app.settings.get(Preferences.MINI_PLAYER));
        remote.open(R.string.skip_length);
        SeekBar bar = Views.find(dialog().getWindow().getDecorView(), SeekBar.class);
        while (remote.focus() != bar) remote.press(KEYCODE_DPAD_UP);
        remote.assertVisible();
        remote.press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT);
        remote.open(android.R.string.ok);
        assertEquals(20, (int) app.settings.get(Preferences.SKIP));
        remote.press(KEYCODE_BACK).open(R.string.audio);
        assertTrue(Views.shows(screen.getWindow().getDecorView(), app.getString(R.string.mono)));
    }

    @Test
    public void keysGetOtherWork() {
        SettingsActivity screen = start(SettingsActivity.class);
        Remote remote = new Remote(screen);
        remote.open(R.string.keys).open(R.string.guide_title);
        dialog();
        remote.assertVisible();
        remote.press(KEYCODE_TV_INPUT);
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        assertEquals(Command.GUIDE, app.bindings.command(KEYCODE_TV_INPUT));
        remote.open(R.string.guide_title).press(KEYCODE_SPACE);
        assertEquals(Command.GUIDE, app.bindings.command(KEYCODE_SPACE));
        remote.open(R.string.guide_title).open(R.string.key_default);
        assertEquals(Command.TOGGLE, app.bindings.command(KEYCODE_SPACE));
        assertNull(app.bindings.command(KEYCODE_TV_INPUT));
    }

    @Test
    public void f1ExplainsTheKeysEverywhere() {
        LibraryActivity screen = start(LibraryActivity.class);
        Remote remote = new Remote(screen).press(KEYCODE_F1);
        assertTrue(dialog().getListView().getCount() > Command.values().length);
        remote.press(KEYCODE_DPAD_UP).assertVisible();
        remote.press(KEYCODE_BACK);
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }

    @Test
    public void searchOpensWithItsKey() {
        LibraryActivity screen = start(LibraryActivity.class);
        Remote remote = new Remote(screen).press(KEYCODE_SEARCH);
        assertTrue(remote.focus() instanceof EditText);
        remote.assertVisible();
    }

    @Test
    public void thePlayerIsUsedWithArrows() {
        PlayerRig rig = new PlayerRig();
        rig.play(A);
        try {
            rig.engine.length = 600_000;
            rig.pass(5000);
            Remote remote = new Remote(rig.screen);
            rig.pass(5000);
            assertFalse(rig.screen.controlled());
            long before = rig.engine.time;
            remote.press(KEYCODE_DPAD_RIGHT);
            assertTrue(rig.engine.time >= before + 10_000);
            remote.press(KEYCODE_DPAD_CENTER);
            assertTrue(rig.screen.controlled());
            remote.assertVisible();
            assertTrue(rig.engine.playing());
            remote.press(KEYCODE_DPAD_CENTER);
            assertFalse(rig.engine.playing());
            remote.open(R.string.scale).open(R.string.picture_adjust);
            assertTrue(rig.screen.panel.open());
            remote.assertVisible();
            remote.open(R.string.picture_mirror);
            assertTrue(rig.engine.look().mirrored());
            remote.press(KEYCODE_BACK);
            assertEquals("Back to the menu", rig.text(R.string.scale), rig.title());
            remote.assertVisible();
            remote.press(KEYCODE_BACK);
            assertFalse(rig.screen.panel.open());
            remote.press(KEYCODE_MEDIA_PLAY);
            assertTrue(rig.engine.playing());
            remote.press(KEYCODE_PERIOD);
            assertEquals(1.1f, rig.engine.speed(), .01f);
            remote.press(KEYCODE_I);
            assertTrue(rig.screen.panel.open());
        } finally {
            rig.close();
        }
    }

    @Test
    public void theLockIsOpenedWithOk() {
        PlayerRig rig = new PlayerRig();
        rig.play(A);
        try {
            Remote remote = new Remote(rig.screen);
            remote.press(KEYCODE_DPAD_CENTER).open(R.string.lock);
            assertTrue(rig.screen.locked());
            rig.pass(6000);
            remote.press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_CENTER);
            assertFalse(rig.screen.locked());
        } finally {
            rig.close();
        }
    }
}
