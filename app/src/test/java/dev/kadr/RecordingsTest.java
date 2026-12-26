package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.shadows.*;

import java.util.*;

public class RecordingsTest extends Layouts {
    private static final long MINUTE = 60_000, HOUR = 60 * MINUTE;
    private static final long NOW = System.currentTimeMillis() / 1000 * 1000;
    private Kadr app;
    private IptvFixture fixture;
    private StreamServer streams;
    private ServiceController<RecordingService> service;

    public RecordingsTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        streams = new StreamServer();
        app.iptv = fixture.iptv;
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        app.plan();
        fixture.add(
                IptvDraft.text(
                        "TV",
                        "#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",Das Erste\n" + streams.root + "/1\n"
                                + "#EXTINF:-1 tvg-id=\"b\",ZDF\n" + streams.root + "/2\n"));
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
    }

    @After
    public void close() {
        if (service != null) service.destroy();
        streams.close();
        fixture.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private IptvEntry channel(int index) {
        return fixture.page(IptvFilter.of(IptvKind.CHANNEL)).get(index);
    }

    private Broadcast broadcast(int channel, String title, long start, long stop, String episode) {
        return new Broadcast(
                channel(channel),
                new Programme("a", start, stop, title, "", "Text", "", "", episode, ""));
    }

    private void limit(int connections) {
        IptvOptions all = IptvOptions.DEFAULT;
        fixture.iptv.changeOptions(
                channel(0).source(),
                new IptvOptions(
                        0, false, 30, connections, 0, all.udpxy(), all.proxy(), all.merge()),
                () -> {});
        settle();
    }

    private List<Recording> recordings() {
        return fixture.<List<Recording>>await(
                done -> fixture.iptv.<List<Recording>>recordings(RecordingStore::list, null, done));
    }

    private List<Appointment> planned() {
        return fixture.<List<Appointment>>await(
                done -> app.planner.list(Recordings.PURPOSE, done));
    }

    private void plan(Appointment wanted) {
        app.recordings.add(wanted, () -> {});
        settle();
    }

    /** Lets the service do what it has been started for. */
    private void serve() {
        Intent started = shadowOf(app).getNextStartedService();
        assertEquals(RecordingService.class.getName(), started.getComponent().getClassName());
        if (service == null) service = Robolectric.buildService(RecordingService.class).create();
        service.get().onStartCommand(started, 0, 1);
        settle();
    }

    @Test
    public void dueProgrammeIsRecordedUntilStopped() throws Exception {
        oneLanguageIsEnough();
        streams.endless("/1");
        plan(app.recordings.plan(broadcast(0, "Tatort", NOW - MINUTE, NOW + HOUR, ""), 2, 10));
        assertTrue("Handled", planned().isEmpty());
        serve();
        long id = recordings().get(0).id();
        assertEquals(Recording.State.RUNNING, recordings().get(0).state());
        assertEquals(NOW + HOUR + 10 * MINUTE, recordings().get(0).until());
        Views.until(() -> app.recordings.progress(id) != null);
        assertNotNull(app.recordings.of(channel(0)));
        assertNull(app.recordings.of(channel(1)));
        app.recordings.stop(id);
        Views.until(() -> app.recordings.of(channel(0)) == null);
        Recording done = recordings().get(0);
        assertEquals(Recording.State.DONE, done.state());
        assertNull(done.failure());
        assertEquals(1, done.parts().size());
        assertTrue(new RecordingFiles(app).size(done.parts().get(0)) > 0);
        assertFalse("No address in the name", done.parts().get(0).contains("127.0.0.1"));
        assertTrue(shadowOf(service.get()).isStoppedBySelf());
        RecordingProvider provider = Robolectric.setupContentProvider(RecordingProvider.class);
        try (var file = provider.openFile(Uri.parse(done.parts().get(0)), "r")) {
            assertEquals(0x47, new java.io.FileInputStream(file.getFileDescriptor()).read());
        }
        app.recordings.delete(done, () -> {});
        settle();
        assertTrue(recordings().isEmpty());
        assertEquals(0, new RecordingFiles(app).size(done.parts().get(0)));
    }

    @Test
    public void providerStaysInItsFolder() {
        oneLanguageIsEnough();
        for (String path : List.of("..%2Fkadr.db", "a/b", ".hidden", ""))
            assertNull(
                    path,
                    RecordingProvider.file(
                            app,
                            Uri.parse(
                                    "content://" + app.getPackageName() + ".recordings/" + path)));
    }

    @Test
    public void restartContinuesInAnotherPart() {
        oneLanguageIsEnough();
        streams.endless("/1");
        plan(app.recordings.plan(broadcast(0, "Tatort", NOW - MINUTE, NOW + HOUR, ""), 0, 0));
        serve();
        long id = recordings().get(0).id();
        Views.until(() -> app.recordings.progress(id) != null);
        service.destroy();
        service = null;
        Views.until(() -> app.recordings.of(channel(0)) == null);
        assertEquals(Recording.State.RUNNING, recordings().get(0).state());
        app.recordings.resume();
        settle();
        serve();
        Views.until(() -> recordings().get(0).parts().size() == 2);
        app.recordings.stop(id);
        Views.until(() -> app.recordings.of(channel(0)) == null);
        assertEquals(Recording.State.DONE, recordings().get(0).state());
        assertEquals(2, new HashSet<>(recordings().get(0).parts()).size());
    }

    @Test
    public void protectedChannelIsRefusedWithAReason() {
        oneLanguageIsEnough();
        streams.text(
                "/1",
                "#EXTM3U\n#EXT-X-TARGETDURATION:1\n#EXT-X-KEY:METHOD=SAMPLE-AES,URI=\"x\"\n"
                        + "#EXTINF:1,\n1.ts\n");
        app.recordings.now(broadcast(0, "Film", NOW, NOW + HOUR, ""), () -> {});
        settle();
        serve();
        Views.until(() -> recordings().get(0).state() == Recording.State.FAILED);
        settle();
        assertEquals("PROTECTED", recordings().get(0).failure());
        var shown =
                shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications();
        assertTrue(
                shown.stream()
                        .anyMatch(
                                each ->
                                        String.valueOf(shadowOf(each).getContentText())
                                                .contains("DRM")));
    }

    @Test
    public void missedRecordingIsReported() {
        oneLanguageIsEnough();
        plan(app.recordings.plan(broadcast(0, "Film", NOW - 2 * HOUR, NOW - HOUR, ""), 0, 0));
        assertEquals(Recording.State.FAILED, recordings().get(0).state());
        app.planner.check(() -> {});
        settle();
        assertEquals("Reported once", 1, recordings().size());
        assertNull(shadowOf(app).getNextStartedService());
    }

    @Test
    public void overlapsAreFoundBeforePlanning() {
        oneLanguageIsEnough();
        limit(1);
        plan(app.recordings.plan(broadcast(0, "A", NOW + HOUR, NOW + 2 * HOUR, ""), 0, 10));
        Appointment next =
                app.recordings.plan(broadcast(1, "B", NOW + 2 * HOUR, NOW + 3 * HOUR, ""), 0, 0);
        Recordings.Check check =
                fixture.<Recordings.Check>await(done -> app.recordings.check(next, done));
        assertEquals("Extra time counts", List.of("A"), check.conflicts());
        assertTrue(check.exclusive());
        limit(2);
        check = fixture.<Recordings.Check>await(done -> app.recordings.check(next, done));
        assertEquals(List.of(), check.conflicts());
        assertFalse(check.exclusive());
        assertTrue(app.recordings.enter(1, 7, 1));
        assertFalse("One at a time", app.recordings.enter(2, 7, 1));
        app.recordings.progress(1, false, 0);
        assertTrue(app.recordings.enter(2, 7, 1));
    }

    private static String xml(String title, long start, String episode) {
        java.time.format.DateTimeFormatter format =
                java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                        .withZone(java.time.ZoneOffset.UTC);
        return "<programme channel=\"a\" start=\""
                + format.format(java.time.Instant.ofEpochMilli(start))
                + "\" stop=\""
                + format.format(java.time.Instant.ofEpochMilli(start + HOUR))
                + "\"><title>" + title + "</title><episode-num>" + episode
                + "</episode-num></programme>";
    }

    private void guide(String... programmes) {
        fixture.page("/g", "<tv>" + String.join("", programmes) + "</tv>");
        fixture.<Object>await(
                done ->
                        fixture.iptv.addGuide(
                                "g",
                                new IptvAccess(fixture.root + "/g"),
                                IptvFixture.listener(done)));
        settle();
    }

    @Test
    public void seriesIsRecordedWithoutRepeats() {
        oneLanguageIsEnough();
        guide(
                xml("Serie", NOW + HOUR, "S1E1"),
                xml("Serie", NOW + 3 * HOUR, "S1E2"),
                xml("Serie", NOW + 5 * HOUR, "S1E1"),
                xml("Serie extra", NOW + 7 * HOUR, "S1E3"));
        Broadcast first = broadcast(0, "Serie", NOW + HOUR, NOW + 2 * HOUR, "S1E1");
        app.recordings.series(first, false, false, 0, 5, () -> {});
        settle();
        assertEquals(
                List.of(NOW + HOUR, NOW + 3 * HOUR),
                planned().stream().map(Appointment::start).toList());
        app.recordings.cancel(planned().get(1), () -> {});
        settle();
        app.recordings.guideChanged();
        settle();
        assertEquals("Taken off by the user", 1, planned().size());
        app.recordings.series(first, false, true, 0, 5, () -> {});
        settle();
        assertEquals("With repeats", 2, planned().size());
        Recording.Rule rule =
                fixture.<List<Recording.Rule>>await(
                                done ->
                                        fixture.iptv.<List<Recording.Rule>>recordings(
                                                RecordingStore::rules, null, done))
                        .get(0);
        app.recordings.removeSeries(rule, () -> {});
        settle();
        assertTrue("Nothing of the series is left", planned().isEmpty());
    }

    @Test
    public void guideOffersRecordingAndWarns() throws Exception {
        limit(1);
        plan(app.recordings.plan(broadcast(1, "Andere", NOW + HOUR, NOW + 3 * HOUR, ""), 0, 0));
        GuideActivity screen = Robolectric.buildActivity(GuideActivity.class).setup().get();
        Broadcast coming = broadcast(0, "Tatort", NOW + 2 * HOUR, NOW + 4 * HOUR, "S1E1");
        ScreenHost host = new ScreenHost(screen, () -> {});
        ProgrammeDetails.show(host, coming, ScreenHost.live(coming.channel()));
        settle();
        press(screen.getString(R.string.record));
        layout(Views.dialog(), "dialog-record");
        Views.press(AlertDialog.BUTTON_POSITIVE);
        layout(Views.dialog(), "dialog-record-conflict");
        assertEquals(1, planned().size());
        Views.press(AlertDialog.BUTTON_POSITIVE);
        assertEquals(2, planned().size());
        ProgrammeDetails.show(host, coming, ScreenHost.live(coming.channel()));
        settle();
        press(screen.getString(R.string.record_cancel));
        assertEquals(1, planned().size());
    }

    private static void press(String label) {
        Views.row(Views.dialog().getWindow().getDecorView(), label).performClick();
        settle();
    }

    @Test
    public void overviewFitsTheScreen() throws Exception {
        RecordingsActivity empty =
                Robolectric.buildActivity(RecordingsActivity.class).setup().get();
        settle();
        layout(empty, 320, 568, "recordings-empty");
        limit(1);
        plan(app.recordings.plan(broadcast(0, "Tatort", NOW + HOUR, NOW + 2 * HOUR, ""), 0, 10));
        plan(app.recordings.plan(broadcast(1, "Tagesschau", NOW + HOUR, NOW + 2 * HOUR, ""), 0, 0));
        guide(xml("Serie", NOW + 30 * HOUR, "S1E1"));
        app.recordings.series(
                broadcast(0, "Serie", NOW + 30 * HOUR, NOW + 31 * HOUR, "S1E1"),
                true,
                false,
                0,
                0,
                () -> {});
        settle();
        plan(app.recordings.plan(broadcast(0, "Verpasst", NOW - 3 * HOUR, NOW - HOUR, ""), 0, 0));
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        shadowOf(app.getSystemService(NotificationManager.class)).setNotificationsEnabled(false);
        RecordingsActivity screen =
                Robolectric.buildActivity(RecordingsActivity.class).setup().get();
        settle();
        layout(screen, 320, 1400, "recordings");
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
    }

    @Test
    public void channelAndTimeAreEnough() throws Exception {
        RecordingsActivity screen =
                Robolectric.buildActivity(RecordingsActivity.class).setup().get();
        settle();
        click(screen, R.string.record_manual);
        Views.input().setText("zdf");
        Views.press(AlertDialog.BUTTON_POSITIVE);
        Views.choose(0);
        View form = layout(Views.dialog(), "dialog-record-manual");
        List<EditText> fields = new ArrayList<>();
        collect(form, fields);
        fields.get(1).setText("25:00");
        fields.get(2).setText("0:30");
        Views.press(AlertDialog.BUTTON_POSITIVE);
        assertNotNull("Not a time", fields.get(1).getError());
        fields.get(1).setText("23:45");
        ((android.widget.Spinner) find(form, android.widget.Spinner.class)).setSelection(1);
        Views.press(AlertDialog.BUTTON_POSITIVE);
        Appointment made = planned().get(0);
        assertEquals("ZDF", made.title());
        assertEquals("Past midnight", 45 * MINUTE, made.stop() - made.start());
    }

    /** Whether the date of today needs two lines depends on the day the tests run. */
    @Test
    public void longDatesAreNotCutOff() throws Exception {
        RecordingsActivity screen =
                Robolectric.buildActivity(RecordingsActivity.class).setup().get();
        settle();
        Form form = new Form(screen, "ZDF");
        form.choice(
                R.string.guide_day, new String[] {"Aujourd’hui  ·  mercredi 30 septembre 2026"}, 0);
        form.show(R.string.record, () -> true);
        layout(Views.dialog(), "dialog-long-date");
    }

    private static void collect(View view, List<EditText> to) {
        if (view instanceof EditText field) to.add(field);
        if (view instanceof android.view.ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) collect(group.getChildAt(i), to);
    }
}
