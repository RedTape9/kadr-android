package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;

import org.robolectric.*;
import org.robolectric.android.controller.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

/** A player on a fake engine. */
final class PlayerRig {
    final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    FakeVideoEngine engine;
    PlaybackService service;
    PlayerActivity screen;
    private ServiceController<PlaybackService> services;
    ActivityController<PlayerActivity> player;

    PlayerRig() {
        Startup.finish(app);
        app.engines = (context, listener) -> engine = new FakeVideoEngine(listener);
    }

    PlayerRig play(String uri, String... queue) {
        services = Robolectric.buildService(PlaybackService.class).create();
        service = services.get();
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        app.queue = queue.length == 0 ? List.of(uri) : List.of(queue);
        open(new Intent(app, PlayerActivity.class).setData(Uri.parse(uri)));
        return this;
    }

    void open(Intent intent) {
        player = Robolectric.buildActivity(PlayerActivity.class, intent).setup();
        screen = player.get();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(10));
        pass(400);
    }

    void pass(long milliseconds) {
        engine.advance(milliseconds);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
        engine.advance(0);
    }

    /** Waits for work in the background. The video stands still, however slow the machine is. */
    void await(BooleanSupplier condition) {
        long until = System.nanoTime() + 120_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue("Too slow", System.nanoTime() < until);
            shadowOf(Looper.getMainLooper()).idle();
            LockSupport.parkNanos(2_000_000);
        }
    }

    void close() {
        player.pause().stop().destroy();
        services.destroy();
    }

    String text(int id, Object... values) {
        return screen.getString(id, values);
    }

    List<View> views(String label) {
        ArrayList<View> found = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(
                        found,
                        label,
                        View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        return found;
    }

    boolean shows(String label) {
        return views(label).stream().anyMatch(View::isShown);
    }

    View view(int id, Object... values) {
        String label = text(id, values);
        for (View view : views(label)) if (view.isShown()) return view;
        throw new AssertionError("Not shown: " + label);
    }

    void click(int id, Object... values) {
        click(text(id, values));
    }

    /** Clicks the button with this label or the row around it. */
    void click(String label) {
        View button = null;
        int nearest = Integer.MAX_VALUE;
        for (View view : views(label)) {
            int distance = 0;
            View target = view;
            while (target != null && !target.hasOnClickListeners()) {
                target = target.getParent() instanceof View parent ? parent : null;
                distance++;
            }
            if (!view.isShown() || target == null || distance >= nearest) continue;
            nearest = distance;
            button = target;
        }
        assertNotNull("Not shown: " + label, button);
        assertTrue(button.performClick());
    }

    /** Selects a row of the open dialog by its beginning. */
    void pick(String row) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        var rows = dialog.getListView().getAdapter();
        List<String> all = new ArrayList<>();
        for (int i = 0; i < rows.getCount(); i++) {
            all.add(rows.getItem(i).toString());
            if (!all.get(i).startsWith(row)) continue;
            dialog.getListView().performItemClick(null, i, i);
            return;
        }
        fail(row + " is not in " + all);
    }

    void pick(int row, Object... values) {
        pick(text(row, values));
    }
}
