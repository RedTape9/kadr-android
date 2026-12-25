package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;

import dev.kadr.sources.SourceException;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.*;

public class DownloadsActivityTest extends Layouts {
    private Kadr app;
    private NetworkFixture fixture;

    public DownloadsActivityTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new NetworkFixture(app);
        app.downloads =
                new Downloads(
                        fixture.database,
                        new Origins(fixture.network, app.iptv),
                        app.library,
                        new DownloadFolder(app, app.settings),
                        Runnable::run,
                        Runnable::run);
    }

    @After
    public void close() {
        fixture.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static AlertDialog dialog() {
        settle();
        return ShadowAlertDialog.getLatestAlertDialog();
    }

    private void add(String title) {
        DownloadQueue queue = new DownloadQueue(fixture.database.getWritableDatabase());
        queue.add("kadr://1/" + title, title);
    }

    @Test
    public void showsTheQueueInEveryState() throws Exception {
        DownloadQueue queue = new DownloadQueue(fixture.database.getWritableDatabase());
        for (String title : List.of("Wartet", "Pausiert", "Fehler", "Fertig")) add(title);
        List<Long> ids = queue.list().stream().map(Download::id).toList();
        for (long id : ids) queue.progress(id, 45_000_000, 1_200_000_000, "");
        queue.state(ids.get(1), Download.State.PAUSED);
        queue.fail(ids.get(2), SourceException.Reason.NO_SPACE);
        queue.file(ids.get(3), "content://a/fertig");
        queue.complete(ids.get(3));
        app.settings.set(DownloadFolder.SETTING, "content://a/tree/1234-ABCD%3AFilme");
        DownloadsActivity screen = Robolectric.buildActivity(DownloadsActivity.class).setup().get();
        settle();
        View root = layout(screen, 320, 568, "downloads");
        bounds(root, "Filme");
        ListView list = (ListView) find(root, ListView.class);
        assertEquals(4, list.getAdapter().getCount());
        list.performItemClick(null, 0, 0);
        settle();
        assertEquals(Download.State.PAUSED, queue.list().get(0).state());
        ((NetworkRow) list.getAdapter().getItem(3)).more().run();
        layout(dialog(), "dialog-download");
        list.performItemClick(null, 3, 3);
        Intent player = shadowOf(screen).getNextStartedActivity();
        assertEquals("content://a/fertig", player.getDataString());
        assertEquals("Fertig", app.library.get("content://a/fertig").title());
    }

    @Test
    public void asksWhereToSaveFirst() throws Exception {
        DownloadsActivity screen = Robolectric.buildActivity(DownloadsActivity.class).setup().get();
        settle();
        layout(screen, 320, 568, "downloads-empty");
        assertNull(dialog());
        NetworkActivity other = Robolectric.buildActivity(NetworkActivity.class).create().get();
        DownloadsActivity.add(other, "kadr://1/a", "A");
        settle();
        assertEquals(
                DownloadsActivity.class.getName(),
                shadowOf(other).getNextStartedActivity().getComponent().getClassName());
        DownloadsActivity asking = Robolectric.buildActivity(DownloadsActivity.class).setup().get();
        layout(dialog(), "dialog-download-folder");
        dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        settle();
        Intent request = shadowOf(asking).getNextStartedActivity();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, request.getAction());
        Uri tree = Uri.parse("content://a/tree/primary%3AMovies");
        shadowOf(asking).receiveResult(request, Activity.RESULT_OK, new Intent().setData(tree));
        settle();
        assertEquals(tree.toString(), app.downloads.folder.address());
        assertNotNull(
                app.getSystemService(android.app.job.JobScheduler.class).getPendingJob(DownloadHost.ID));
    }
}
