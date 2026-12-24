package dev.kadr;

import static dev.kadr.Views.*;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.view.View;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "en-w400dp-h900dp")
public class PlaylistActivityTest {
    private static final Uri FILE = Uri.parse("content://files/list.m3u8");
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private PlaylistActivity screen;

    @Before
    public void fill() {
        Startup.finish(app);
        for (String name : List.of("A", "B", "C")) app.library.add("content://v/" + name, name);
        app.playlists.put("X", List.of("content://v/A", "content://v/B", "content://v/C"));
        app.smart.put("Neu", Filter.NONE.with(Filter.Progress.UNSEEN));
    }

    private View open(String name) {
        Intent intent = new Intent(app, PlaylistActivity.class).putExtra("name", name);
        screen = Robolectric.buildActivity(PlaylistActivity.class, intent).setup().get();
        idle();
        return screen.getWindow().getDecorView();
    }

    private List<String> items(String name) {
        return app.playlists.items(name).stream()
                .map(uri -> uri.substring(uri.length() - 1))
                .toList();
    }

    @Test
    public void orderChangesWithoutTouch() {
        View root = open("X");
        all(root, "Change position").get(0).performClick();
        choose(3);
        assertEquals(List.of("B", "C", "A"), items("X"));
        all(root, "Remove").get(1).performClick();
        assertEquals(List.of("B", "A"), items("X"));
        row(root, "B").performClick();
        assertEquals(List.of("content://v/B", "content://v/A"), app.queue);
        assertEquals(
                "content://v/B", shadowOf(screen).getNextStartedActivity().getDataString());
    }

    @Test
    public void playlistIsRenamedCopiedAndDeleted() {
        View root = open("X");
        row(root, "More").performClick();
        choose(0);
        input().setText("Neu");
        press(-1);
        assertNotNull(input().getError());
        input().setText("Y");
        press(-1);
        assertTrue(shows(root, "Y"));
        assertEquals(List.of("Y"), app.playlists.names());
        row(root, "More").performClick();
        choose(1);
        press(-1);
        assertEquals(items("Y"), items("Y – copy"));
        row(open("Y"), "More").performClick();
        choose(3);
        press(-1);
        assertTrue(screen.isFinishing());
        assertEquals(List.of("Y – copy"), app.playlists.names());
    }

    @Test
    public void dynamicPlaylistFollowsTheLibraryAndItsRule() {
        app.library.progress("content://v/B", 500, 1000);
        View root = open("Neu");
        assertTrue(shows(root, "2 videos · Not started"));
        assertFalse(shows(root, "B"));
        assertFalse(shows(root, "Change position"));
        row(root, "More").performClick();
        choose(0);
        choose(0);
        choose(2);
        assertEquals(Filter.Progress.STARTED, app.smart.get("Neu").progress());
        assertTrue(shows(root, "B"));
        assertFalse(shows(root, "A"));
    }

    @Test
    public void exportWritesTheChosenFormat() throws Exception {
        View root = open("X");
        row(root, "More").performClick();
        choose(2);
        choose(2);
        Intent picker = shadowOf(screen).getNextStartedActivity();
        assertEquals("X.pls", picker.getStringExtra(Intent.EXTRA_TITLE));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        shadowOf(app.getContentResolver()).registerOutputStream(FILE, out);
        shadowOf(screen)
                .receiveResult(picker, Activity.RESULT_OK, new Intent().setData(FILE));
        until(() -> out.size() > 0);
        assertTrue(out.toString().startsWith("[playlist]\nFile1=A\nTitle1=A"));
    }

    private static void until(java.util.function.BooleanSupplier done) throws Exception {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) {
            idle();
            Thread.sleep(10);
        }
        idle();
        assertTrue(done.getAsBoolean());
    }

    @Test
    public void importMatchesTheLibraryAndReportsTheRest() throws Exception {
        LibraryActivity library = Robolectric.buildActivity(LibraryActivity.class).setup().get();
        row(library.getWindow().getDecorView(), "Playlists").performClick();
        assertEquals("Neu · dynamic", dialog().getListView().getItemAtPosition(1));
        press(-3);
        shadowOf(app.getContentResolver())
                .registerInputStream(
                        FILE,
                        new ByteArrayInputStream(
                                "#EXTM3U\n#PLAYLIST:Fern\nx/C\nfile:///etc/hosts\n#EXTINF:1,S\nhttp://h/s\n"
                                        .getBytes(StandardCharsets.UTF_8)));
        shadowOf(library)
                .receiveResult(
                        shadowOf(library).getNextStartedActivity(),
                        Activity.RESULT_OK,
                        new Intent().setData(FILE));
        until(() -> dialog().isShowing());
        assertEquals("Fern", input().getText().toString());
        press(-1);
        assertEquals(List.of("content://v/C", "http://h/s"), app.playlists.items("Fern"));
        assertEquals("S", app.library.get("http://h/s").title());
        assertTrue(shadowOf(dialog()).getMessage().toString().startsWith("1 entry was skipped"));
    }

    @Test
    public void runningQueueIsRearranged() {
        open("X");
        Playback playback = new Playback(List.of("content://v/A", "content://v/B"), "content://v/A");
        String[] selected = new String[1];
        View root =
                QueueDialog.show(screen, playback, uri -> selected[0] = uri)
                        .getWindow()
                        .getDecorView();
        assertEquals(1, all(root, "Remove").size());
        all(root, "Change position").get(0).performClick();
        choose(3);
        assertEquals(List.of("content://v/B", "content://v/A"), playback.queue());
        assertEquals("content://v/A", playback.current());
        row(root, "Remove").performClick();
        assertEquals(List.of("content://v/A"), playback.queue());
        row(root, "A").performClick();
        assertEquals("content://v/A", selected[0]);
    }
}
