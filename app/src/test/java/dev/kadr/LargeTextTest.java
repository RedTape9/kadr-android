package dev.kadr;

import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Looper;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.Duration;
import java.util.*;

/** No text is cut off with letters twice as large. */
public class LargeTextTest extends Layouts {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();

    public LargeTextTest(String language) {
        super(language);
    }

    @Before
    public void enlarge() {
        large = true;
        RuntimeEnvironment.setFontScale(2);
    }

    private <T extends Activity> T start(Class<T> type) {
        T screen = Robolectric.buildActivity(type).setup().get();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
        return screen;
    }

    private void dialog(String name) throws Exception {
        layout(ShadowAlertDialog.getLatestAlertDialog(), "large-dialog-" + name);
    }

    @Test
    public void libraryIsComplete() throws Exception {
        layout(start(LibraryActivity.class), 360, 720, "large-library-empty");
        app.library.add("https://a.example/1", "Alpha");
        app.library.add("https://a.example/2", "");
        app.library.progress("https://a.example/1", 65_000, 5_400_000);
        for (LibraryPreferences.View view : LibraryPreferences.View.values()) {
            app.settings.set(LibraryPreferences.VIEW, view);
            LibraryActivity library = start(LibraryActivity.class);
            layout(library, 360, 720, "large-library-" + view);
        }
        LibraryActivity library = start(LibraryActivity.class);
        click(library, R.string.sort_order);
        dialog("sort");
        click(library, R.string.open_link);
        dialog("link");
        click(library, R.string.filter);
        dialog("filter");
    }

    @Test
    public void historyAndTitlesAreComplete() throws Exception {
        app.library.add("https://a.example/1", "Dark S01E01.mkv");
        app.library.add("https://a.example/2", "Dark S01E02.mkv");
        layout(start(HistoryActivity.class), 360, 720, "large-history-empty");
        app.library.progress("https://a.example/1", 65_000, 5_400_000);
        layout(start(HistoryActivity.class), 360, 720, "large-history");
        WorkActivity work =
                Robolectric.buildActivity(
                                WorkActivity.class,
                                new Intent().putExtra("video", "https://a.example/1"))
                        .setup()
                        .get();
        layout(work, 360, 1200, "large-title");
        click(work, R.string.more);
        dialog("title-menu");
    }

    @Test
    public void settingsAreComplete() throws Exception {
        SettingsActivity screen = start(SettingsActivity.class);
        layout(screen, 360, 1600, "large-settings");
        for (SettingsEntry area : SettingsCatalog.root().children) {
            String name = screen.getResources().getResourceEntryName(area.title);
            screen.enter(area);
            layout(screen, 360, 4000, "large-settings-" + name);
            for (SettingsEntry entry : area.children)
                if (entry.children.isEmpty() && entry.opens() && entry.checked(screen) == null) {
                    entry.open(screen);
                    if (ShadowAlertDialog.getLatestAlertDialog() != null)
                        dialog(screen.getResources().getResourceEntryName(entry.title));
                }
            screen.onBackPressed();
        }
    }

    @Test
    public void televisionIsComplete() throws Exception {
        layout(start(LiveActivity.class), 360, 720, "large-live");
        SourcesActivity sources = start(SourcesActivity.class);
        layout(sources, 360, 720, "large-sources");
        click(sources, R.string.iptv_source_add);
        dialog("source");
    }

    @Test
    public void thePlayerIsComplete() throws Exception {
        PlayerRig rig = new PlayerRig();
        rig.play("https://a.example/film.mkv", "https://a.example/film.mkv", "https://a.example/2");
        try {
            layout(rig.screen, 360, 720, "large-player");
            layout(rig.screen, 720, 360, "large-player-landscape");
            rig.click(R.string.scale);
            rig.pick(R.string.picture_adjust);
            layout(rig.screen, 360, 720, "large-player-panel");
            layout(rig.screen, 720, 360, "large-player-panel-landscape");
            rig.screen.panel.close();
            rig.service.session.reconnect(0, 1000);
            rig.engine.fail(Failure.NETWORK);
            rig.service.session.diagnosed(rig.service.session.current(), Failure.DENIED);
            rig.pass(400);
            layout(rig.screen, 360, 720, "large-player-failure");
            layout(rig.screen, 720, 360, "large-player-failure-landscape");
        } finally {
            rig.close();
        }
    }
}
