package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.widget.EditText;

import dev.kadr.iptv.*;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.shadows.*;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class RemindersTest extends Layouts {
    private static final long MINUTE = 60_000, HOUR = 60 * MINUTE;
    private static final long NOW = System.currentTimeMillis() / 1000 * 1000;
    private Kadr app;
    private IptvFixture fixture;

    public RemindersTest(String language) {
        super(language);
    }

    @Before
    public void open() throws Exception {
        app = (Kadr) RuntimeEnvironment.getApplication();
        fixture = new IptvFixture(app, app.settings);
        app.iptv = fixture.iptv;
        app.logos = new Logos(app, new Http(1000, 1000), Runnable::run);
        app.plan();
        fixture.add(
                IptvDraft.text(
                        "TV",
                        "#EXTM3U\n#EXTINF:-1 tvg-id=\"a\",Das Erste\nhttp://h/1\n"
                                + "#EXTINF:-1 tvg-id=\"b\",ZDF\nhttp://h/2\n"));
    }

    @After
    public void close() {
        fixture.close();
    }

    private static void settle() {
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static String time(long at) {
        return DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
                .withZone(ZoneOffset.UTC)
                .format(Instant.ofEpochMilli(at));
    }

    private static String programme(String title, long start) {
        return "<programme channel=\"a\" start=\"" + time(start) + "\" stop=\"" + time(start + HOUR)
                + "\"><title>" + title + "</title></programme>";
    }

    private void guide(String... programmes) {
        fixture.page("/g", "<tv>" + String.join("", programmes) + "</tv>");
        List<GuideInfo> known =
                fixture.<List<GuideInfo>>await(
                        done -> fixture.iptv.<List<GuideInfo>>guides(IptvGuides::list, null, done));
        if (known.isEmpty())
            fixture.<Object>await(
                    done ->
                            fixture.iptv.addGuide(
                                    "g",
                                    new IptvAccess(fixture.root + "/g"),
                                    IptvFixture.listener(done)));
        else
            fixture.<Object>await(
                    done ->
                            fixture.iptv.updateGuide(
                                    known.get(0).id(), IptvFixture.listener(done)));
        settle();
    }

    private Broadcast broadcast(long start) {
        IptvEntry channel = fixture.page(IptvFilter.of(IptvKind.CHANNEL)).get(0);
        return new Broadcast(
                channel, new Programme("a", start, start + HOUR, "Tatort", "", "", "", "", ""));
    }

    private void remind(long start, int lead, boolean change) {
        app.reminders.add(app.reminders.plan(broadcast(start), lead, change), () -> {});
        settle();
    }

    private List<Appointment> reminders() {
        return fixture.<List<Appointment>>await(app.reminders::list);
    }

    private ShadowNotificationManager notifications() {
        return shadowOf(app.getSystemService(NotificationManager.class));
    }

    private ShadowAlarmManager alarms() {
        return shadowOf((AlarmManager) app.getSystemService(Context.ALARM_SERVICE));
    }

    private void ring() {
        new AlarmReceiver().onReceive(app, new Intent());
        settle();
    }

    @Test
    public void nextReminderHasAnAlarm() {
        oneLanguageIsEnough();
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
        remind(NOW + 5 * HOUR, 10, false);
        remind(NOW + 2 * HOUR, 5, false);
        assertEquals(1, alarms().getScheduledAlarms().size());
        assertEquals(NOW + 2 * HOUR - 5 * MINUTE, alarms().peekNextScheduledAlarm().getTriggerAtMs());
        app.reminders.remove(reminders().get(0), () -> {});
        settle();
        assertEquals(
                NOW + 5 * HOUR - 10 * MINUTE, alarms().peekNextScheduledAlarm().getTriggerAtMs());
        app.reminders.remove(reminders().get(0), () -> {});
        settle();
        assertTrue(alarms().getScheduledAlarms().isEmpty());
    }

    @Test
    public void dueReminderIsShownOnce() {
        oneLanguageIsEnough();
        // Set five minutes before now, because the clock of the app cannot be moved.
        Appointment due =
                Appointment.of(Reminders.PURPOSE, broadcast(NOW + 4 * MINUTE), NOW - MINUTE, "");
        app.reminders.add(due, () -> {});
        settle();
        assertEquals(1, notifications().size());
        Notification shown = notifications().getAllNotifications().get(0);
        assertEquals("Tatort", shadowOf(shown).getContentTitle());
        assertTrue(shadowOf(shown).getContentText().toString().contains("Das Erste"));
        Intent opens = shadowOf(shown.contentIntent).getSavedIntent();
        assertTrue(LiveLayer.wanted(opens));
        assertNull("No address leaves the app", opens.getData());
        assertTrue(reminders().isEmpty());
        ring();
        assertEquals(1, notifications().size());
    }

    @Test
    public void openAppSwitchesToTheChannel() {
        oneLanguageIsEnough();
        RemindersActivity front = Robolectric.buildActivity(RemindersActivity.class).setup().get();
        settle();
        Appointment due = Appointment.of(Reminders.PURPOSE, broadcast(NOW), NOW - 1, "switch");
        app.reminders.add(due, () -> {});
        settle();
        Intent next = shadowOf(front).getNextStartedActivity();
        assertTrue(LiveLayer.wanted(next));
        assertEquals(0, notifications().size());
    }

    @Test
    public void announcedReminderSwitchesLater() {
        oneLanguageIsEnough();
        Appointment due =
                Appointment.of(
                        Reminders.PURPOSE, broadcast(NOW + 4 * MINUTE), NOW - MINUTE, "switch");
        app.reminders.add(due, () -> {});
        settle();
        assertEquals(1, notifications().size());
        assertEquals("Still to come", NOW + 4 * MINUTE, reminders().get(0).due());
    }

    @Test
    public void remindersFollowTheirProgramme() {
        oneLanguageIsEnough();
        guide(programme("Tatort", NOW + 5 * HOUR));
        remind(NOW + 5 * HOUR, 10, false);
        guide(programme("Tagesschau", NOW + 5 * HOUR), programme("Tatort", NOW + 6 * HOUR));
        assertEquals(NOW + 6 * HOUR, reminders().get(0).start());
        assertEquals(NOW + 6 * HOUR - 10 * MINUTE, reminders().get(0).due());
    }

    @Test
    public void keywordsReportWhatIsNew() {
        oneLanguageIsEnough();
        guide(programme("Tatort: Alt", NOW + 5 * HOUR));
        fixture.<Boolean>await(
                done ->
                        fixture.iptv.keywords(
                                keywords -> {
                                    keywords.add("TATORT", NOW);
                                    keywords.add("tatort ", NOW);
                                    return true;
                                },
                                false,
                                done));
        guide(programme("Tatort: Alt", NOW + 5 * HOUR));
        assertEquals("Known already", 0, notifications().size());
        guide(programme("Tatort: Alt", NOW + 5 * HOUR), programme("Tatort: Neu", NOW + 9 * HOUR));
        assertEquals(1, notifications().size());
        String text =
                shadowOf(notifications().getAllNotifications().get(0)).getContentText().toString();
        assertTrue(text, text.contains("Tatort: Neu") && text.contains("Das Erste"));
    }

    @Test
    public void overviewFitsTheScreen() throws Exception {
        RemindersActivity empty = Robolectric.buildActivity(RemindersActivity.class).setup().get();
        settle();
        layout(empty, 320, 568, "reminders-empty");
        click(empty, R.string.keyword_add);
        AlertDialog form = ShadowAlertDialog.getLatestAlertDialog();
        layout(form, "dialog-keyword");
        ((EditText) find(form.getWindow().getDecorView(), EditText.class)).setText("Tatort");
        form.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        settle();
        guide(programme("Tatort", NOW + 5 * HOUR));
        remind(NOW + 5 * HOUR, 5, false);
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        notifications().setNotificationsEnabled(false);
        RemindersActivity screen = Robolectric.buildActivity(RemindersActivity.class).setup().get();
        settle();
        View root = layout(screen, 320, 568, "reminders");
        bounds(root, screen.getString(R.string.remind_remove));
        layout(screen, 320, 900, "reminders-all");
        ShadowAlarmManager.setCanScheduleExactAlarms(true);
    }

    @Test
    public void detailsOfferAReminder() throws Exception {
        GuideActivity screen = Robolectric.buildActivity(GuideActivity.class).setup().get();
        Broadcast coming = broadcast(NOW + 5 * HOUR);
        ScreenHost host = new ScreenHost(screen, () -> {});
        ProgrammeDetails.show(host, coming, ScreenHost.live(coming.channel()));
        settle();
        press(screen.getString(R.string.remind));
        AlertDialog form = ShadowAlertDialog.getLatestAlertDialog();
        layout(form, "dialog-reminder");
        form.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        settle();
        assertEquals(coming.name(), reminders().get(0).name());
        ProgrammeDetails.show(host, coming, ScreenHost.live(coming.channel()));
        settle();
        press(screen.getString(R.string.remind_remove));
        assertTrue(reminders().isEmpty());
    }

    private static void press(String label) {
        ArrayList<View> found = new ArrayList<>();
        ShadowAlertDialog.getLatestAlertDialog()
                .getWindow()
                .getDecorView()
                .findViewsWithText(found, label, View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        settle();
    }
}
