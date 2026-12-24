package dev.kadr;

import static dev.kadr.Views.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.view.*;
import android.widget.EditText;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

import java.io.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h900dp")
public class BackupsTest {
    private static final Uri FILE = Uri.parse("content://files/backup.json");
    private static final String SECRET = "https://h.example/live?token=geheim";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private SettingsActivity screen;

    @Before
    public void open() {
        Startup.finish(app);
        app.sync = new FolderSync(app, Runnable::run, Runnable::run);
        screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        tap("Backup");
    }

    private void tap(String label) {
        row(screen.getWindow().getDecorView(), label).performClick();
        idle();
    }

    private void answer() {
        shadowOf(screen)
                .receiveResult(
                        shadowOf(screen).getNextStartedActivity(),
                        Activity.RESULT_OK,
                        new Intent().setData(FILE));
        idle();
    }

    private ByteArrayOutputStream save() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        shadowOf(app.getContentResolver()).registerOutputStream(FILE, out);
        tap("Create backup");
        answer();
        return out;
    }

    private void load(byte[] data) {
        shadowOf(app.getContentResolver()).registerInputStream(FILE, new ByteArrayInputStream(data));
        tap("Restore backup");
        AlertDialog before = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        answer();
        until(() -> dialog() != null && dialog() != before);
    }

    private static List<EditText> inputs() {
        List<EditText> found = new ArrayList<>();
        collect(dialog().getWindow().getDecorView(), found);
        return found;
    }

    private static void collect(View view, List<EditText> found) {
        if (view instanceof EditText input) found.add(input);
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), found);
    }

    @Test
    public void backupReplacesWhatCameAfterIt() {
        app.library.add("https://h.example/a.mp4", "A");
        app.library.progress("https://h.example/a.mp4", 500, 1000);
        app.settings.set(Preferences.SKIP, 45);
        ByteArrayOutputStream out = save();
        until(() -> "Backup saved".equals(ShadowToast.getTextOfLatestToast()));
        app.library.add("https://h.example/b.mp4", "B");
        app.library.remove("https://h.example/a.mp4");
        app.settings.set(Preferences.SKIP, 5);
        load(out.toByteArray());
        assertEquals("Library: 1", dialog().getListView().getItemAtPosition(1));
        press(AlertDialog.BUTTON_NEUTRAL);
        assertNotNull(app.library.get("https://h.example/b.mp4"));
        press(AlertDialog.BUTTON_POSITIVE);
        assertNull(app.library.get("https://h.example/b.mp4"));
        assertEquals(500, app.library.get("https://h.example/a.mp4").position());
        assertEquals(45, (int) app.settings.get(Preferences.SKIP));
    }

    @Test
    public void onlyChosenAreasAreMerged() {
        app.library.add("https://h.example/a.mp4", "A");
        app.settings.set(Preferences.SKIP, 45);
        ByteArrayOutputStream out = save();
        until(() -> "Backup saved".equals(ShadowToast.getTextOfLatestToast()));
        app.settings.set(Preferences.SKIP, 5);
        app.library.remove("https://h.example/a.mp4");
        load(out.toByteArray());
        choose(0);
        press(AlertDialog.BUTTON_POSITIVE);
        assertEquals(5, (int) app.settings.get(Preferences.SKIP));
        assertNotNull(app.library.get("https://h.example/a.mp4"));
    }

    @Test
    public void secretsNeedAPassword() {
        app.library.add(SECRET, "Geheim");
        ByteArrayOutputStream out = save();
        until(() -> dialog() != null);
        assertEquals(0, out.size());
        inputs().get(0).setText("kurz");
        press(AlertDialog.BUTTON_POSITIVE);
        assertNotNull(inputs().get(0).getError());
        inputs().get(0).setText("langes Passwort");
        press(AlertDialog.BUTTON_POSITIVE);
        assertNotNull(inputs().get(1).getError());
        inputs().get(1).setText("langes Passwort");
        press(AlertDialog.BUTTON_POSITIVE);
        until(() -> "Backup saved".equals(ShadowToast.getTextOfLatestToast()));
        assertFalse(out.toString().contains("geheim"));
        app.library.remove(SECRET);
        load(out.toByteArray());
        AlertDialog question = dialog();
        input().setText("falsches Passwort");
        press(AlertDialog.BUTTON_POSITIVE);
        until(() -> inputs().get(0).getError() != null);
        input().setText("langes Passwort");
        press(AlertDialog.BUTTON_POSITIVE);
        until(() -> dialog() != question);
        press(AlertDialog.BUTTON_POSITIVE);
        assertEquals("Geheim", app.library.get(SECRET).title());
    }

    @Test
    public void damagedFileChangesNothing() {
        app.library.add("https://h.example/a.mp4", "A");
        load("{\"format\":".getBytes());
        assertTrue(shadowOf(dialog()).getMessage().toString().contains("Nothing was changed"));
        assertEquals(1, app.library.list("", false).size());
    }
}
