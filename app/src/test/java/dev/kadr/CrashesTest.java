package dev.kadr;

import static dev.kadr.Views.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w360dp-h900dp")
public class CrashesTest {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();

    @Before
    public void start() {
        Startup.finish(app);
    }

    private LibraryActivity library() {
        LibraryActivity screen = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        idle();
        return screen;
    }

    @Test
    public void crashIsRecordedAndPassedOn() {
        var before = Thread.getDefaultUncaughtExceptionHandler();
        try {
            Throwable[] passed = new Throwable[1];
            Thread.setDefaultUncaughtExceptionHandler((thread, crash) -> passed[0] = crash);
            app.crashes.watch();
            Exception crash = new IllegalStateException("https://h.example/film.mkv");
            Thread.getDefaultUncaughtExceptionHandler()
                    .uncaughtException(Thread.currentThread(), crash);
            assertSame(crash, passed[0]);
            assertTrue(app.crashes.exists());
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before);
        }
    }

    @Test
    public void reportIsMentionedOnceAndOnlySharedOnRequest() {
        app.crashes.record(new IllegalStateException("https://h.example/film.mkv"), "main");
        LibraryActivity screen = library();
        AlertDialog notice = dialog();
        assertEquals("Kadr stopped unexpectedly", shadowOf(notice).getTitle().toString());
        press(AlertDialog.BUTTON_POSITIVE);
        String text = shadowOf(dialog()).getMessage().toString();
        assertTrue(text, text.contains("java.lang.IllegalStateException"));
        assertFalse(text, text.contains("film"));
        assertNull(shadowOf(screen).getNextStartedActivity());
        press(AlertDialog.BUTTON_POSITIVE);
        Intent chosen = shadowOf(screen).getNextStartedActivity();
        assertEquals(Intent.ACTION_CHOOSER, chosen.getAction());
        Intent send = chosen.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class);
        assertEquals(text, send.getStringExtra(Intent.EXTRA_TEXT));
        AlertDialog before = dialog();
        library();
        assertSame(before, dialog());
    }

    @Test
    public void reportCanBeDeleted() {
        app.crashes.record(new IllegalStateException(), "main");
        SettingsActivity screen = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        row(screen.getWindow().getDecorView(), "About").performClick();
        row(screen.getWindow().getDecorView(), "Crash report").performClick();
        press(AlertDialog.BUTTON_NEUTRAL);
        assertFalse(app.crashes.exists());
        assertTrue(shows(screen.getWindow().getDecorView(), "No crash recorded"));
    }

    @Test
    public void withoutACrashThereIsNothingToSay() {
        library();
        assertNull(dialog());
    }
}
