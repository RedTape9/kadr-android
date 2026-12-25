package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ComponentName;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;

import java.io.InputStream;
import java.net.URL;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Pausing and rewinding a channel, with a real server and a player that reads like VLC. */
public class LiveShiftTest extends Layouts {
    private static final long HOUR = 3_600_000;
    private static final IptvFilter CHANNELS = IptvFilter.of(IptvKind.CHANNEL);
    private Kadr app;
    private IptvFixture fixture;
    private StreamServer streams;
    private FakeVideoEngine engine;
    private PlaybackService service;
    private PlayerActivity player;
    private ServiceController<RecordingService> recorder;
    private InputStream reading;

    public LiveShiftTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        streams = new StreamServer();
        app.iptv = fixture.iptv;
        app.plan();
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        app.engines =
                (context, listener) -> {
                    engine = new FakeVideoEngine(listener);
                    engine.length = 0;
                    return engine;
                };
        service = Robolectric.setupService(PlaybackService.class);
        shadowOf(app)
                .setComponentNameAndServiceForBindService(
                        new ComponentName(app, PlaybackService.class),
                        service.onBind(new Intent()));
    }

    @After
    public void close() throws Exception {
        if (reading != null) reading.close();
        if (service.live != null) service.live.stop();
        if (recorder != null) recorder.destroy();
        streams.close();
        fixture.close();
    }

    private void channels(String attributes) {
        StringBuilder list = new StringBuilder("#EXTM3U\n");
        for (int i = 1; i <= 2; i++) {
            streams.broadcast("/" + i);
            list.append("#EXTINF:-1 tvg-id=\"c" + i + "\" " + attributes + ",Sender " + i + "\n"
                    + streams.root + "/" + i + "\n");
        }
        fixture.add(IptvDraft.text("TV", list.toString()));
    }

    private void limit(int connections) {
        fixture.iptv.changeOptions(
                fixture.page(CHANNELS).get(0).source(),
                new IptvOptions(0, false, 30, connections, 0, "", "", false),
                () -> {});
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void play(int index) {
        app.live = new LiveRequest(CHANNELS, index, fixture.page(CHANNELS).get(index));
        player =
                Robolectric.buildActivity(PlayerActivity.class, new Intent().setAction("live"))
                        .setup()
                        .get();
        pass(100);
    }

    private void pass(long milliseconds) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
        engine.advance(milliseconds);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
    }

    private String loaded() {
        return engine.loaded.get(engine.loaded.size() - 1);
    }

    private boolean buffered() {
        return loaded().startsWith("http://127.0.0.1:") && !loaded().startsWith(streams.root);
    }

    /** What VLC does with the address it was given. */
    private int read() throws Exception {
        if (reading != null) reading.close();
        reading = new URL(loaded()).openStream();
        byte[] packet = new byte[188];
        new java.io.DataInputStream(reading).readFully(packet);
        assertEquals("A whole packet", 0x47, packet[0]);
        return packet[20] & 0xff;
    }

    private void fill(long milliseconds) {
        Views.until(() -> app.buffer != null && app.buffer.end() >= milliseconds);
    }

    @Test
    public void pausedChannelGoesOnWhereItWasStopped() throws Exception {
        oneLanguageIsEnough();
        channels("");
        play(0);
        assertEquals("Nothing is kept without need", streams.root + "/1", loaded());
        assertNull(service.live.shifted());
        service.toggle();
        pass(100);
        assertTrue(loaded(), buffered());
        assertEquals("The address on this device needs no proxy", "", engine.options.proxy());
        assertEquals("Starts where it was paused", 0, read());
        fill(60_000);
        pass(100);
        assertFalse(engine.playing());
        assertTrue(service.live.shifted().behind() > 50_000);
        int opened = engine.loaded.size();
        service.toggle();
        pass(1000);
        assertTrue(engine.playing());
        assertEquals("Without another connection", opened, engine.loaded.size());
        assertTrue(service.live.behind());
        service.live.moveTo(30_000);
        pass(100);
        assertEquals(30, read(), 1);
        service.live.rewind(-ShiftBar.STEP);
        pass(100);
        assertEquals(20, read(), 1);
        service.live.backToLive();
        pass(100);
        assertTrue(read() >= 55);
        assertFalse(service.live.behind());
        assertEquals("A single connection to the provider", 1, streams.most.get());
        service.step(1);
        pass(400);
        assertEquals(streams.root + "/2", loaded());
        assertNull("Deleted with the change of channel", app.buffer);
        java.io.File folder = new java.io.File(app.getCacheDir(), "live");
        Views.until(() -> folder.list() == null || folder.list().length == 0);
        Views.until(() -> streams.connections.get() == 0);
    }

    @Test
    public void bufferCanAlwaysRun() throws Exception {
        app.settings.set(LiveShift.MODE, LiveShift.Mode.ALWAYS);
        channels("");
        play(0);
        assertTrue(buffered());
        read();
        fill(40_000);
        pass(500);
        assertTrue(service.live.rewindable());
        assertFalse(service.live.behind());
        layout(player, 320, 568, "live-shift");
        service.live.rewind(-20_000);
        pass(500);
        assertTrue(service.live.behind());
        layout(player, 320, 568, "live-shift-behind");
        layout(player, 720, 360, "live-shift-wide");
    }

    @Test
    public void unsuitableChannelIsPlayedDirectly() {
        oneLanguageIsEnough();
        app.settings.set(LiveShift.MODE, LiveShift.Mode.ALWAYS);
        channels("");
        streams.text(
                "/1",
                "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",URI=\"a.m3u8\"\n"
                        + "#EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO=\"a\"\nv.m3u8\n");
        play(0);
        assertTrue(buffered());
        assertThrows(java.io.IOException.class, this::read);
        Views.until(() -> app.buffer.failure() != null);
        engine.fail(Failure.NETWORK);
        pass(400);
        assertEquals(streams.root + "/1", loaded());
        assertNull(app.buffer);
    }

    private void guide() {
        DateTimeFormatter format =
                DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").withZone(ZoneOffset.UTC);
        long now = System.currentTimeMillis();
        fixture.page(
                "/g",
                "<tv><programme channel=\"c1\" start=\""
                        + format.format(Instant.ofEpochMilli(now - HOUR))
                        + "\" stop=\""
                        + format.format(Instant.ofEpochMilli(now + HOUR))
                        + "\"><title>Film</title></programme></tv>");
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
    }

    @Test
    public void archiveOfTheProviderIsPreferred() {
        oneLanguageIsEnough();
        app.settings.set(LiveShift.MODE, LiveShift.Mode.ALWAYS);
        channels("catchup=\"append\" catchup-days=\"3\" catchup-source=\"?from={utc}\"");
        guide();
        play(0);
        service.toggle();
        pass(100);
        assertNull(app.buffer);
        long paused = System.currentTimeMillis() / 1000;
        assertFalse("Short pauses need nothing", service.live.continueFromArchive());
        service.live.rewind(-60_000);
        pass(400);
        String past = loaded();
        assertTrue(past, past.startsWith(streams.root + "/1?from="));
        assertEquals(paused - 60, Long.parseLong(past.substring(past.indexOf('=') + 1)), 5);
        assertTrue(service.live.behind());
        service.live.backToLive();
        pass(400);
        assertTrue(service.live.channel());
        service.step(1);
        pass(400);
        assertEquals("Zapping goes on", "Sender 2", service.live.request().title());
    }

    private void serve() {
        Intent started = shadowOf(app).getNextStartedService();
        while (!started.getComponent().getClassName().endsWith("RecordingService"))
            started = shadowOf(app).getNextStartedService();
        recorder = Robolectric.buildService(RecordingService.class).create();
        recorder.get().onStartCommand(started, 0, 1);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private Broadcast broadcast(int channel) {
        long now = System.currentTimeMillis();
        return new Broadcast(
                fixture.page(CHANNELS).get(channel),
                new Programme("", now, now + HOUR, "Film", "", "", "", "", ""));
    }

    private long recording() {
        Recording running = app.recordings.of(fixture.page(CHANNELS).get(0));
        Recordings.Progress progress =
                running == null ? null : app.recordings.progress(running.id());
        return progress == null ? 0 : progress.bytes();
    }

    @Test
    public void recordingAndPlayerShareTheOnlyConnection() throws Exception {
        oneLanguageIsEnough();
        channels("");
        limit(1);
        play(0);
        app.recordings.now(broadcast(0), () -> {});
        shadowOf(Looper.getMainLooper()).idle();
        serve();
        Views.until(this::buffered);
        pass(100);
        read();
        Views.until(() -> recording() > 0);
        assertEquals(1, streams.most.get());
        // The other channel would need a second one.
        service.step(1);
        pass(400);
        assertTrue(service.live.occupied());
        assertFalse(service.session.active());
        assertFalse("Not even tried", streams.asked.contains("/2"));
        long before = recording();
        Views.until(() -> recording() > before + 50_000);
        assertEquals("The recording goes on by itself", 1, streams.most.get());
        service.step(-1);
        pass(400);
        assertTrue(buffered());
        assertFalse(service.live.occupied());
    }

    @Test
    public void plannedRecordingComesBeforeAnotherChannel() {
        oneLanguageIsEnough();
        channels("");
        limit(1);
        play(1);
        app.recordings.now(broadcast(0), () -> {});
        shadowOf(Looper.getMainLooper()).idle();
        serve();
        Views.until(() -> "Sender 1".equals(service.live.request().title()));
        pass(400);
        assertTrue(buffered());
        Views.until(() -> recording() > 0);
    }

    @Test
    public void remainsOfACrashAreRemoved() throws Exception {
        oneLanguageIsEnough();
        java.io.File old = new java.io.File(app.getCacheDir(), "live/7");
        assertTrue(old.mkdirs() && new java.io.File(old, "0.ts").createNewFile());
        LiveBuffer.clean(app);
        assertFalse(old.exists());
    }
}
