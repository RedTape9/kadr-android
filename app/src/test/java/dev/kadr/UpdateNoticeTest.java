package dev.kadr;

import static dev.kadr.Views.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.IOException;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h900dp")
public class UpdateNoticeTest {
    private static final String PAGE =
            "https://github.com/RedTape9/kadr-android/releases/tag/v99.0.0";
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private int asked;

    @Before
    public void start() {
        Startup.finish(app);
        app.updates =
                new UpdateNotice(
                        app,
                        () -> {
                            asked++;
                            return "{\"tag_name\":\"v99.0.0\"}";
                        });
    }

    private void lastAskedDaysAgo(int days) {
        long last = System.currentTimeMillis() - days * 86_400_000L;
        new PreferenceStore(app, "updates").write("last", Long.toString(last));
    }

    private LibraryActivity library() {
        LibraryActivity screen = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        idle();
        return screen;
    }

    @Test
    public void newVersionIsNamedOnceAndOnlyLinked() {
        lastAskedDaysAgo(2);
        LibraryActivity screen = library();
        until(() -> dialog() != null);
        assertEquals("Kadr 99.0.0 is available", shadowOf(dialog()).getTitle().toString());
        press(AlertDialog.BUTTON_POSITIVE);
        Intent opened = shadowOf(screen).getNextStartedActivity();
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        assertEquals(PAGE, opened.getDataString());
        AlertDialog before = dialog();
        library();
        assertSame(before, dialog());
        assertEquals(1, asked);

        SettingsActivity settings = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        row(settings.getWindow().getDecorView(), "About").performClick();
        assertTrue(shows(settings.getWindow().getDecorView(), "Kadr 99.0.0 is available"));
    }

    @Test
    public void nothingIsAskedOnTheFirstDayOrWhenSwitchedOff() {
        library();
        lastAskedDaysAgo(2);
        app.settings.set(Updates.CHECK, false);
        library();
        assertNull(dialog());
        assertEquals(0, asked);
    }

    @Test
    public void failureStaysSilent() {
        lastAskedDaysAgo(2);
        boolean[] failed = new boolean[1];
        app.updates =
                new UpdateNotice(
                        app,
                        () -> {
                            failed[0] = true;
                            throw new IOException();
                        });
        library();
        until(() -> failed[0]);
        assertNull(dialog());
    }
}
