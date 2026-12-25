package dev.kadr;

import android.app.*;
import android.os.Handler;
import android.os.Looper;

import dev.kadr.iptv.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/** Plans recordings and series, starts them in time and knows how the running ones are doing. */
final class Recordings implements Planner.Handler {
    static final Appointment.Purpose PURPOSE = Appointment.Purpose.RECORDING;
    private static final String CHANNEL = "recorded";
    private static final int RESULTS = 1 << 21, OVERLAP = 1 << 22;
    private static final long MINUTE = 60_000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Kadr app;
    private final Planner planner;

    /**
     * @param receiving false while the connection is lost
     */
    record Progress(boolean receiving, long bytes) {}

    private record Running(Recording recording, RecordingRun run, Task task) {}

    private final Map<Long, Running> tasks = new ConcurrentHashMap<>();
    private final Map<Long, Progress> progress = new ConcurrentHashMap<>();
    /** Sources of the connected recordings. */
    private final Map<Long, Long> connected = new HashMap<>();
    /** Sources the player is connected to. */
    private List<Long> watched = List.of();

    Recordings(Kadr app, Planner planner) {
        this.app = app;
        this.planner = planner;
        planner.handle(PURPOSE, this);
    }

    Appointment plan(Broadcast broadcast, int before, int after) {
        return RecordingPlan.of(broadcast.programme(), before, after, 0).at(broadcast);
    }

    /**
     * @param conflicts what is in the way; empty if nothing is
     * @param exclusive whether nothing else of the source can be watched meanwhile
     */
    record Check(List<String> conflicts, boolean exclusive) {}

    void check(Appointment wanted, Consumer<Check> result) {
        app.iptv.recordings(
                store -> new Check(store.conflicts(wanted), store.exclusive(wanted.source())),
                new Check(List.of(), false),
                result);
    }

    void add(Appointment wanted, Runnable done) {
        planner.add(wanted, done);
    }

    /** One that belongs to a series is remembered, so that it is not planned again. */
    void cancel(Appointment planned, Runnable done) {
        if (RecordingPlan.read(planned.options()).rule() == 0) planner.remove(planned, done);
        else
            app.iptv.schedule(
                    schedule -> {
                        schedule.finish(planned);
                        return true;
                    },
                    false,
                    finished -> planner.check(done));
    }

    /** Records at once what is on. */
    void now(Broadcast broadcast, Runnable done) {
        begin(plan(broadcast, 0, 0), true, done);
    }

    @Override
    public long due(Appointment appointment, long now) {
        if (RecordingPlan.until(appointment) <= now) missed(appointment, now);
        else begin(appointment, false, () -> {});
        return 0;
    }

    private void missed(Appointment appointment, long now) {
        app.iptv.recordings(
                store -> {
                    if (store.done(appointment)) return null;
                    long id = store.create(appointment, now, IptvException.Reason.TIMEOUT);
                    return title(store.concealed(id), appointment.title());
                },
                null,
                title -> {
                    if (title != null)
                        show(
                                RESULTS + (int) appointment.id(),
                                title,
                                app.getString(R.string.record_missed));
                });
    }

    /** Notifications must not tell what the active profile is not meant to see. */
    private String title(boolean concealed, String title) {
        return concealed ? app.getString(R.string.record_title) : title;
    }

    private void begin(Appointment wanted, boolean again, Runnable done) {
        long now = System.currentTimeMillis();
        app.iptv.recordings(
                store -> {
                    if (again || !store.done(wanted)) store.create(wanted, now, null);
                    return true;
                },
                false,
                created -> {
                    launch();
                    done.run();
                });
    }

    private void launch() {
        try {
            RecordingService.start(app);
        } catch (IllegalStateException forbidden) {
            // Without permission for exact alarms, Android may not let the app start by itself.
            interrupted();
        }
    }

    /** Only the user can go on. */
    void interrupted() {
        show(
                RESULTS,
                app.getString(R.string.record_title),
                app.getString(R.string.record_open_app));
    }

    /** Goes on with what was interrupted by a restart. */
    void resume() {
        app.iptv.recordings(
                store -> !store.running().isEmpty(),
                false,
                running -> {
                    if (running && tasks.isEmpty()) launch();
                });
    }

    void guideChanged() {
        planSeries(() -> {});
    }

    void series(Broadcast example, boolean any, boolean repeats, int before, int after, Runnable done) {
        app.iptv.recordings(
                store -> {
                    store.addRule(example, any, repeats, before, after);
                    return true;
                },
                false,
                added -> planSeries(done));
    }

    private void planSeries(Runnable done) {
        long now = System.currentTimeMillis();
        app.iptv.recordings(
                store -> {
                    Set<String> conflicts = new LinkedHashSet<>();
                    for (Appointment each : store.planSeries(now))
                        if (!store.conflicts(each).isEmpty() && !store.locked(each))
                            conflicts.add(each.title());
                    return conflicts;
                },
                Set.<String>of(),
                conflicts -> {
                    if (!conflicts.isEmpty())
                        show(
                                OVERLAP,
                                app.getString(R.string.record_conflict),
                                String.join(", ", conflicts));
                    planner.check(done);
                });
    }

    void removeSeries(Recording.Rule rule, Runnable done) {
        app.iptv.recordings(
                store -> {
                    store.removeRule(rule.id());
                    return true;
                },
                false,
                removed -> planner.check(done));
    }

    void stop(long recording) {
        Running running = tasks.get(recording);
        if (running != null) running.task().cancel();
    }

    /** Deletes the files, too. */
    void delete(Recording recording, Runnable done) {
        stop(recording.id());
        app.iptv.recordings(
                store -> {
                    Recording now = store.find(recording.id());
                    RecordingFiles files = new RecordingFiles(app);
                    if (now != null) now.parts().forEach(files::delete);
                    store.delete(recording.id());
                    return true;
                },
                false,
                deleted -> {
                    recording.parts().forEach(app::forget);
                    done.run();
                });
    }

    /** Null while nothing is known about it. */
    Progress progress(long recording) {
        return progress.get(recording);
    }

    /** The running recording of a channel, or null. */
    Recording of(IptvEntry channel) {
        for (Running each : tasks.values()) {
            Recording recording = each.recording();
            if (recording.source() == channel.source() && recording.key().equals(channel.key()))
                return recording;
        }
        return null;
    }

    /** Lists a recording that the player itself has made. */
    void adopt(String title, IptvEntry channel, long begun, String file) {
        long now = System.currentTimeMillis();
        String options = new RecordingPlan(0, 0, 0, "", "", 0).write();
        Appointment made =
                new Appointment(
                        0,
                        PURPOSE,
                        channel.source(),
                        channel.key(),
                        channel.name(),
                        title,
                        begun,
                        now,
                        begun,
                        options);
        app.iptv.recordings(
                store -> {
                    long id = store.create(made, begun, null);
                    store.addPart(id, RecordingFiles.adopt(app, file).toString());
                    store.finish(id, null);
                    return true;
                },
                false,
                adopted -> app.iptv.parental.load(() -> {}));
    }

    // The rest is for the service.

    void running(Recording recording, RecordingRun run, Task task) {
        tasks.put(recording.id(), new Running(recording, run, task));
    }

    /** The service ends, but the recording is not over. */
    void suspend(long recording) {
        tasks.remove(recording);
    }

    /** Whether the user has not been overruled by the system. */
    boolean wanted(long recording) {
        return tasks.containsKey(recording);
    }

    void progress(long recording, boolean receiving, long bytes) {
        progress.put(recording, new Progress(receiving, bytes));
        if (!receiving) leave(recording);
    }

    /**
     * Takes one of the connections of a source.
     *
     * @param limit 0 if unknown
     */
    synchronized boolean enter(long recording, long source, int limit) {
        connected.remove(recording);
        int used = Collections.frequency(connected.values(), source);
        if (limit > 0 && used >= limit) return false;
        if (limit > 0 && used + Collections.frequency(watched, source) >= limit) {
            Running wanting = tasks.get(recording);
            if (wanting != null) main.post(() -> takeOver(wanting.recording()));
            return false;
        }
        connected.put(recording, source);
        return true;
    }

    private void takeOver(Recording recording) {
        if (app.player != null) app.player.yieldTo(recording);
    }

    // The rest is for the player.

    /** Tells which connections the player uses: one source for each. */
    synchronized void watching(List<Long> sources) {
        watched = sources;
    }

    /** How many connections of a source recordings need. */
    int recording(long source) {
        int needed = 0;
        for (Running each : tasks.values()) if (each.recording().source() == source) needed++;
        return needed;
    }

    /** Whether recordings need all connections of a source. */
    boolean full(long source, int limit) {
        return limit > 0 && recording(source) >= limit;
    }

    /** Lets a recording look for a connection again, because it can share that of the player. */
    void reconnect(long recording) {
        Running running = tasks.get(recording);
        if (running != null) running.run().reconnect();
    }

    private synchronized void leave(long recording) {
        connected.remove(recording);
    }

    void finished(Recording recording, IptvException.Reason failure) {
        tasks.remove(recording.id());
        progress.remove(recording.id());
        leave(recording.id());
        boolean concealed = app.iptv.parental.protects(recording.name());
        app.iptv.parental.load(() -> {});
        if (failure != null)
            show(
                    RESULTS + (int) recording.id(),
                    title(concealed, recording.title()),
                    app.getString(
                            R.string.record_failed, IptvTexts.reason(app, failure)));
    }

    private void show(int id, String title, String text) {
        NotificationManager notifications = app.getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(
                new NotificationChannel(
                        CHANNEL,
                        app.getString(R.string.record_results),
                        NotificationManager.IMPORTANCE_DEFAULT));
        notifications.notify(
                id,
                new Notification.Builder(app, CHANNEL)
                        .setSmallIcon(R.drawable.ic_record)
                        .setContentTitle(title)
                        .setContentText(text)
                        .setStyle(new Notification.BigTextStyle().bigText(text))
                        .setContentIntent(RecordingsActivity.tap(app))
                        .setAutoCancel(true)
                        .build());
    }
}
