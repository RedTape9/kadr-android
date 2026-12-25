package dev.kadr;

import android.app.*;
import android.content.Intent;

import java.util.List;
import java.util.function.Consumer;

/** Tells the user about programmes, or switches to them. */
final class Reminders implements Planner.Handler {
    static final Appointment.Purpose PURPOSE = Appointment.Purpose.REMINDER;
    private static final String CHANNEL = "reminders";
    private static final String SWITCH = "switch";
    private static final int KEYWORDS = 1 << 20;
    private static final long MINUTE = 60_000;
    private final Kadr app;
    private final Planner planner;

    Reminders(Kadr app, Planner planner) {
        this.app = app;
        this.planner = planner;
        planner.handle(PURPOSE, this);
    }

    /**
     * @param lead minutes before the start
     * @param change whether to switch to the channel at the start
     */
    Appointment plan(Broadcast broadcast, int lead, boolean change) {
        long start = broadcast.programme().start();
        long due = start - lead * MINUTE;
        // Nobody needs a reminder at once of what was just on the screen.
        if (due <= System.currentTimeMillis()) due = start;
        return Appointment.of(PURPOSE, broadcast, due, change ? SWITCH : "");
    }

    void add(Appointment appointment, Runnable done) {
        planner.add(appointment, done);
    }

    void remove(Appointment appointment, Runnable done) {
        planner.remove(appointment, done);
    }

    void list(Consumer<List<Appointment>> result) {
        planner.list(PURPOSE, result);
    }

    @Override
    public long due(Appointment reminder, long now) {
        if (reminder.stop() <= now) return 0;
        boolean change = reminder.options().equals(SWITCH);
        boolean starts = now >= reminder.start() - 1000;
        Screen front = app.front();
        if (change && starts && front != null && interruptible(front)) {
            front.startActivity(LiveLayer.intent(front, reminder.source(), reminder.key()));
            return 0;
        }
        // The announcement from before the start may still be there.
        if (!starts || !announced(reminder)) announce(reminder, now);
        return change && !starts ? reminder.start() : 0;
    }

    /** Not out of the mode for children, the private area or a locked app. */
    private boolean interruptible(Screen front) {
        boolean kids = app.player != null && app.player.kids.active();
        return !kids
                && !app.lock.locked()
                && !(front instanceof LockActivity)
                && !(front instanceof PrivateActivity);
    }

    private boolean announced(Appointment reminder) {
        for (var each : notifications().getActiveNotifications())
            if (each.getId() == (int) reminder.id()) return true;
        return false;
    }

    private NotificationManager notifications() {
        return app.getSystemService(NotificationManager.class);
    }

    private void announce(Appointment reminder, long now) {
        app.iptv.schedule(
                schedule -> schedule.locked(reminder),
                false,
                locked -> {
                    if (!locked) tell(reminder, now);
                });
    }

    private void tell(Appointment reminder, long now) {
        String when =
                app.getString(
                        R.string.remind_starts,
                        Texts.clock(app, reminder.start()),
                        reminder.channel());
        show(
                (int) reminder.id(),
                reminder.title(),
                when,
                LiveLayer.intent(app, reminder.source(), reminder.key()),
                reminder.stop() - now);
    }

    /** After a guide was loaded. */
    void guideChanged() {
        long now = System.currentTimeMillis();
        app.iptv.adjustSchedule(now, () -> planner.check(() -> {}));
        app.iptv.keywords(
                keywords -> keywords.news(now),
                java.util.Map.<Keywords.Keyword, List<IptvGuides.Hit>>of(),
                news -> news.forEach(this::announce));
    }

    private void announce(Keywords.Keyword keyword, List<IptvGuides.Hit> hits) {
        IptvGuides.Hit first = hits.get(0);
        long now = System.currentTimeMillis();
        String next =
                first.programme().title()
                        + "\n"
                        + GuideTexts.longDay(app, first.programme().start(), now)
                        + "  ·  "
                        + Texts.clock(app, first.programme().start())
                        + "  ·  "
                        + first.channel().name();
        String more =
                app.getResources()
                        .getQuantityString(R.plurals.keyword_hits, hits.size(), hits.size());
        show(
                KEYWORDS + (int) keyword.id(),
                app.getString(R.string.keyword_found, keyword.text()),
                next + "\n" + more,
                new Intent(app, RemindersActivity.class),
                0);
    }

    /**
     * @param lasting how long the notification is of any use in milliseconds, or 0
     */
    private void show(int id, String title, String text, Intent open, long lasting) {
        notifications()
                .createNotificationChannel(
                        new NotificationChannel(
                                CHANNEL,
                                app.getString(R.string.remind_title),
                                NotificationManager.IMPORTANCE_HIGH));
        PendingIntent tap =
                PendingIntent.getActivity(
                        app,
                        id,
                        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder builder =
                new Notification.Builder(app, CHANNEL)
                        .setSmallIcon(R.drawable.ic_tv)
                        .setContentTitle(title)
                        .setContentText(text.replace("\n", "  ·  "))
                        .setStyle(new Notification.BigTextStyle().bigText(text))
                        .setCategory(Notification.CATEGORY_REMINDER)
                        .setContentIntent(tap)
                        .setAutoCancel(true);
        if (lasting > 0) builder.setTimeoutAfter(lasting);
        notifications().notify(id, builder.build());
    }

    boolean allowed() {
        return notifications().areNotificationsEnabled();
    }
}
