package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Looper;
import android.view.*;
import android.view.accessibility.*;
import android.widget.TextView;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.ShadowAlertDialog;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class GuideTest extends Layouts {
    private static final long HOUR = 3_600_000;
    private static final long NOW = System.currentTimeMillis();
    private Kadr app;
    private IptvFixture fixture;

    public GuideTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.plan();
        app.guide = null;
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
    }

    @After
    public void close() {
        fixture.close();
    }

    private static String time(long at) {
        return DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                .withZone(ZoneOffset.UTC)
                .format(Instant.ofEpochMilli(at));
    }

    /** Programmes of 45 minutes; the running one is number 0 and started 15 minutes ago. */
    private void fill(int channels, int before, int after) {
        StringBuilder list = new StringBuilder("#EXTM3U\n");
        StringBuilder guide = new StringBuilder("<tv>");
        for (int i = 1; i <= channels; i++) {
            list.append("#EXTINF:-1 tvg-id=\"c" + i + "\" catchup=\"shift\" catchup-days=\""
                    + (i % 2 == 1 ? 3 : 0) + "\",Sender " + i + "\nhttp://h/" + i + "\n");
            for (int p = -before; p <= after; p++) {
                long start = NOW - HOUR / 4 + p * HOUR * 3 / 4;
                guide.append("<programme channel=\"c" + i + "\" start=\"" + time(start)
                        + "\" stop=\"" + time(start + HOUR * 3 / 4) + "\"><title>Sendung " + i + "." + p
                        + "</title><desc>Text</desc><category>Krimi</category><episode-num>S1E2"
                        + "</episode-num><rating><value>12</value></rating></programme>");
            }
        }
        fixture.add(IptvDraft.text("TV", list.toString()));
        fixture.page("/g", guide + "</tv>");
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));
    }

    private View show(Screen screen, int width, int height, String name) throws Exception {
        for (int i = 0; i < 4; i++) {
            layout(screen, width, height, name);
            settle();
        }
        return layout(screen, width, height, name);
    }

    private GuideActivity start() {
        GuideActivity screen = Robolectric.buildActivity(GuideActivity.class).setup().get();
        settle();
        return screen;
    }

    private static GuideGrid grid(View root) {
        if (root instanceof GuideGrid grid) return grid;
        if (root instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                GuideGrid found = grid(group.getChildAt(i));
                if (found != null) return found;
            }
        return null;
    }

    private static void press(View view, int... keys) {
        for (int key : keys) {
            // What is needed may have to be read first.
            title((GuideGrid) view);
            view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            settle();
        }
    }

    private static String title(GuideGrid grid) {
        for (int i = 0; i < 3 && grid.focused() == null; i++) settle();
        GuideGrid.Cell cell = grid.focused();
        return cell == null || !cell.known() ? null : cell.slot().programme().title();
    }

    @Test
    public void fitsUprightAndWideScreens() throws Exception {
        fill(30, 4, 40);
        View root = show(start(), 320, 568, "guide");
        assertEquals("Sendung 1.0", title(grid(root)));
        RuntimeEnvironment.setQualifiers("+w800dp-h480dp-land");
        show(start(), 800, 480, "guide-wide");
    }

    @Test
    public void arrowsMoveThroughTimeAndChannels() throws Exception {
        fill(30, 4, 40);
        GuideGrid grid = grid(show(start(), 320, 568, "guide"));
        int later = rtl() ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        int earlier = rtl() ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
        press(grid, later);
        assertEquals("Sendung 1.1", title(grid));
        press(grid, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("Sendung 3.1", title(grid));
        press(grid, earlier, earlier);
        assertEquals("Sendung 3.-1", title(grid));
        for (int i = 0; i < 20; i++) press(grid, KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals(22, grid.row());
        for (int i = 0; i < 3; i++) {
            grid.cells();
            settle();
        }
        assertTrue(
                "The focus stays visible",
                grid.cells().stream().anyMatch(c -> c.row() == 22 && c.area().bottom <= grid.getHeight()));
        press(grid, KeyEvent.KEYCODE_DPAD_CENTER);
        AlertDialog details = ShadowAlertDialog.getLatestAlertDialog();
        layout(details, "dialog-programme");
        ArrayList<View> button = new ArrayList<>();
        details.getWindow()
                .getDecorView()
                .findViewsWithText(
                        button, app.getString(R.string.guide_watch), View.FIND_VIEWS_WITH_TEXT);
        button.get(0).performClick();
        assertEquals("Sender 23", app.live.entry().name());
        assertEquals(22, app.live.index());
    }

    @Test
    public void screenReadersFindEveryVisibleProgramme() throws Exception {
        fill(3, 1, 4);
        GuideGrid grid = grid(show(start(), 320, 568, "guide-few"));
        AccessibilityNodeProvider nodes = grid.getAccessibilityNodeProvider();
        assertNotNull(nodes.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID));
        GuideNodes ids = (GuideNodes) nodes;
        GuideGrid.Cell running =
                grid.cells().stream()
                        .filter(c -> c.known() && c.slot().programme().title().equals("Sendung 1.0"))
                        .findFirst()
                        .get();
        AccessibilityNodeInfo node = nodes.createAccessibilityNodeInfo(ids.id(running));
        String text = node.getContentDescription().toString();
        assertTrue(text, text.startsWith("Sendung 1.0, Sender 1, "));
        assertTrue(text, text.contains(app.getString(R.string.guide_replayable)));
        assertTrue(node.isClickable());
        assertTrue(nodes.performAction(ids.id(running), AccessibilityNodeInfo.ACTION_CLICK, null));
        settle();
        assertTrue(ShadowAlertDialog.getLatestAlertDialog().isShowing());
    }

    @Test
    public void daysAndPrimeTimeAreOneStepAway() throws Exception {
        fill(3, 1, 150);
        GuideActivity screen = start();
        GuideGrid grid = grid(show(screen, 320, 568, "guide-few"));
        ZoneId zone = ZoneId.systemDefault();
        String evening = Texts.clock(screen, Timeline.clock(NOW, 20, 15, zone));
        ArrayList<View> found = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(found, evening, View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        show(screen, 320, 568, "guide-evening");
        title(grid);
        Slot slot = grid.focused().slot();
        long prime = Timeline.clock(NOW, 20, 15, zone);
        assertTrue(slot.start() <= prime && prime < slot.stop());
        click(screen, R.string.guide_day);
        settle();
        AlertDialog days = ShadowAlertDialog.getLatestAlertDialog();
        layout(days, "dialog-days");
        int today = days.getListView().getCheckedItemPosition();
        days.getListView().performItemClick(null, today + 2, today + 2);
        settle();
        assertEquals(
                Timeline.day(NOW, 2, zone), Timeline.day(grid.visibleFrom() + HOUR, 0, zone));
        click(screen, R.string.guide_now);
        settle();
        show(screen, 320, 568, "guide-few");
        assertEquals("Sendung 1.0", title(grid));
    }

    @Test
    public void oneChannelFillsAList() throws Exception {
        fill(3, 1, 80);
        GuideActivity screen = start();
        GuideGrid grid = grid(show(screen, 320, 568, "guide-few"));
        grid.open(grid.cells().get(0));
        settle();
        View root = show(screen, 320, 568, "guide-day");
        bounds(root, "Sendung 1.0");
        click(screen, R.string.guide_day_next);
        settle();
        View next = show(screen, 320, 568, "guide-day");
        ArrayList<View> gone = new ArrayList<>();
        next.findViewsWithText(gone, "Sendung 1.0", View.FIND_VIEWS_WITH_TEXT);
        assertTrue(gone.stream().noneMatch(v -> ((TextView) v).getText().toString().equals("Sendung 1.0")));
        screen.onBackPressed();
        assertFalse(screen.isFinishing());
        screen.onBackPressed();
        assertTrue(screen.isFinishing());
    }

    @Test
    public void thousandChannelsForAWeekStayQuick() throws Exception {
        oneLanguageIsEnough();
        fill(1000, 0, 7 * 32);
        GuideActivity screen = start();
        GuideGrid grid = grid(show(screen, 360, 640, "guide-many"));
        long begin = System.nanoTime();
        for (int i = 0; i < 60; i++) {
            grid.turn(i % 3 == 0 ? 2 : 0, 1);
            settle();
            layout(screen, 360, 640, "guide-many");
        }
        long each = (System.nanoTime() - begin) / 60 / 1_000_000;
        assertTrue(each + " ms for a page", each < 500);
        assertTrue(grid.cells().size() < 100);
    }
}
