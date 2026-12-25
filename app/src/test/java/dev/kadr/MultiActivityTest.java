package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlertDialog;
import android.content.*;
import android.media.*;
import android.os.Looper;
import android.view.View;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;

import java.time.Duration;
import java.util.*;

public class MultiActivityTest extends Layouts {
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private final List<FakeVideoEngine> engines = new ArrayList<>();
    private Kadr app;
    private IptvFixture fixture;
    private PlaybackService service;
    private ActivityController<MultiActivity> screens;

    public MultiActivityTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.plan();
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        app.engines =
                (context, listener) -> {
                    FakeVideoEngine engine = new FakeVideoEngine(listener);
                    engine.length = 0;
                    engines.add(engine);
                    return engine;
                };
        app.pictures = device -> 9;
        service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
        StringBuilder list = new StringBuilder("#EXTM3U\n");
        for (int i = 1; i <= 9; i++) list.append("#EXTINF:-1,Sender " + i + "\nhttp://h/" + i + "\n");
        fixture.add(IptvDraft.text("TV", list.toString()));
    }

    @After
    public void close() {
        if (screens != null) screens.pause().stop().destroy();
        fixture.close();
    }

    private MultiActivity show(int channels) {
        app.multi = fixture.page(CHANNELS).subList(0, channels);
        screens = Robolectric.buildActivity(MultiActivity.class).setup();
        pass();
        return screens.get();
    }

    private void pass() {
        for (int i = 0; i < 3; i++) {
            for (FakeVideoEngine each : List.copyOf(engines)) each.advance(500);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        }
    }

    private MultiPlayer player() {
        return service.multi();
    }

    /** Engines that play a channel; the first one belongs to the ordinary player. */
    private FakeVideoEngine engine(int channel) {
        for (FakeVideoEngine each : engines)
            if (!each.released
                    && each.loaded.size() > 0
                    && each.loaded.get(each.loaded.size() - 1).equals("http://h/" + channel))
                return each;
        return null;
    }

    private void limit(int connections) {
        fixture.iptv.changeOptions(
                fixture.page(CHANNELS).get(0).source(),
                new IptvOptions(0, false, 30, connections, 0, "", "", false),
                () -> {});
        pass();
    }

    @Test
    public void onlyTheChosenPictureCanBeHeard() {
        oneLanguageIsEnough();
        MultiActivity screen = show(3);
        assertEquals(3, player().tiles().size());
        for (int i = 1; i <= 3; i++) {
            assertTrue(engine(i).playing());
            assertEquals(i == 1 ? 100 : 0, engine(i).volume());
        }
        tile(screen, "Sender 2").performClick();
        assertEquals(0, engine(1).volume());
        assertEquals(100, engine(2).volume());
        FakeVideoEngine second = engine(2);
        player().remove(player().selected());
        assertTrue(second.released);
        assertEquals("Another one is heard now", 100, engine(1).volume());
        player().swap(player().tiles().get(0), player().tiles().get(1));
        assertEquals("Sender 3", player().tiles().get(0).channel.name());
        FakeVideoEngine third = engine(3);
        screens.pause().stop();
        assertTrue("Nothing is loaded out of sight", third.released);
        screens.start().resume();
        pass();
        assertEquals("Sender 3", player().tiles().get(0).channel.name());
    }

    private static View tile(MultiActivity screen, String name) {
        ArrayList<View> found = new ArrayList<>();
        screen.getWindow()
                .getDecorView()
                .findViewsWithText(found, name, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertFalse(name, found.isEmpty());
        return found.get(0);
    }

    @Test
    public void deviceAndSourceLimitThePictures() {
        oneLanguageIsEnough();
        app.pictures = device -> 4;
        limit(2);
        show(6);
        assertEquals("As many as the device can show", player().most(), player().tiles().size());
        assertTrue(player().most() < 6);
        assertNotNull(ShadowToast.getTextOfLatestToast());
        List<MultiTile> tiles = player().tiles();
        assertEquals(MultiTile.State.PLAYING, tiles.get(1).state());
        assertEquals(MultiTile.State.OCCUPIED, tiles.get(2).state());
        assertNull("Not even tried", engine(3));
        player().remove(tiles.get(0));
        pass();
        assertEquals("The free connection is used", MultiTile.State.PLAYING, tiles.get(2).state());
    }

    @Test
    public void recordingGetsAConnection() {
        oneLanguageIsEnough();
        limit(2);
        show(2);
        assertFalse(app.recordings.enter(99, player().tiles().get(0).source(), 2));
        long now = System.currentTimeMillis();
        Recording wanted =
                new Recording(
                        99, player().tiles().get(0).source(), "x", "", "", now, now, now, now,
                        RecordingPlan.read(""), Recording.State.RUNNING, null, List.of());
        service.yieldTo(wanted);
        assertEquals(MultiTile.State.PLAYING, player().tiles().get(0).state());
        assertEquals(MultiTile.State.OCCUPIED, player().tiles().get(1).state());
        assertTrue(app.recordings.enter(99, wanted.source(), 2));
        app.recordings.finished(wanted, null);
    }

    @Test
    public void lostChannelComesBackAndThenGivesUp() {
        oneLanguageIsEnough();
        show(2);
        FakeVideoEngine first = engine(1);
        first.fail(Failure.NETWORK);
        assertEquals(MultiTile.State.LOADING, player().tiles().get(0).state());
        for (int i = 0; i < 3; i++) pass();
        assertEquals(MultiTile.State.PLAYING, player().tiles().get(0).state());
        assertTrue(engine(2).playing());
        for (int i = 0; i < 100 && player().tiles().get(0).state() != MultiTile.State.FAILED; i++) {
            if (player().tiles().get(0).state() == MultiTile.State.PLAYING)
                first.fail(Failure.NETWORK);
            pass();
        }
        assertEquals(MultiTile.State.FAILED, player().tiles().get(0).state());
        assertEquals(MultiTile.State.PLAYING, player().tiles().get(1).state());
    }

    @Test
    public void callsInterruptEverything() {
        oneLanguageIsEnough();
        show(2);
        var request =
                shadowOf(app.getSystemService(AudioManager.class)).getLastAudioFocusRequest();
        assertNotNull(request);
        player().focus(AudioFocus.Change.LOST_CAN_DUCK);
        assertTrue(engine(1).ducked);
        player().focus(AudioFocus.Change.LOST_BRIEFLY);
        assertFalse(engine(1).playing() || engine(2).playing());
        player().focus(AudioFocus.Change.GAINED);
        pass();
        assertTrue(engine(1).playing() && engine(2).playing());
        assertFalse(engine(1).ducked);
        player().toggle();
        player().focus(AudioFocus.Change.GAINED);
        assertFalse("Paused by the user", engine(1).playing());
    }

    @Test
    public void lockedChannelStaysDark() {
        oneLanguageIsEnough();
        Parental parental = app.iptv.parental;
        List<IptvEntry> before = fixture.page(CHANNELS);
        parental.lock(List.of(before.get(0)), true, () -> {});
        pass();
        app.multi = fixture.page(CHANNELS.withLocked(true)).subList(0, 2);
        screens = Robolectric.buildActivity(MultiActivity.class).setup();
        pass();
        assertEquals(MultiTile.State.LOCKED, player().tiles().get(0).state());
        assertNull(engine(1));
        assertNotNull(engine(2));
    }

    @Test
    public void viewsAreSaved() {
        oneLanguageIsEnough();
        MultiActivity screen = show(3);
        Views.row(screen.getWindow().getDecorView(), app.getString(R.string.multi_sets))
                .performClick();
        Views.choose(0);
        Views.input().setText("Bundesliga");
        Views.press(AlertDialog.BUTTON_POSITIVE);
        player().clear();
        fixture.update(fixture.page(CHANNELS).get(0).source());
        Views.row(screen.getWindow().getDecorView(), app.getString(R.string.multi_sets))
                .performClick();
        Views.choose(1);
        pass();
        assertEquals(3, player().tiles().size());
        IptvArchive.Content saved =
                fixture.<IptvArchive.Content>await(done -> fixture.iptv.archive(done));
        assertTrue(Json.write(saved.open()).contains("Bundesliga"));
    }

    @Test
    public void ordinaryPlayerGivesUpItsConnection() {
        oneLanguageIsEnough();
        app.live = new LiveRequest(CHANNELS, 0, fixture.page(CHANNELS).get(0));
        Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("live")).setup();
        pass();
        FakeVideoEngine main = engines.get(0);
        assertTrue(main.playing());
        show(2);
        assertFalse(main.playing());
        assertEquals("Closed, not just paused", -1, main.position());
        assertFalse(service.live.active());
    }

    @Test
    public void picturesFitEveryScreen() throws Exception {
        MultiActivity screen = show(4);
        player().tiles().get(2).giveWay();
        pass();
        View root = fit(screen, 720, 360, "multi-grid");
        Views.row(root, screen.getString(R.string.multi_arrange)).performClick();
        fit(screen, 720, 360, "multi-focus");
        fit(screen, 320, 568, "multi-upright");
        player().clear();
        shadowOf(Looper.getMainLooper()).idle();
        layout(screen, 320, 568, "multi-empty");
    }

    /** The pictures follow the size of the screen, so it has to be known first. */
    private View fit(MultiActivity screen, int width, int height, String name) throws Exception {
        layout(screen, width, height, name);
        screen.arrange();
        return layout(screen, width, height, name);
    }
}
