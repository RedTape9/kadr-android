package dev.kadr;

import android.app.*;
import android.content.*;
import android.net.wifi.WifiManager;
import android.os.*;

import dev.kadr.iptv.*;

import java.util.*;

/**
 * Records in the background, each recording on a thread of its own. What has to run is read from
 * the database, so recordings go on after the app or the device was restarted.
 */
public final class RecordingService extends Service {
    private static final String CHANNEL = "recording";
    private static final String STOP = "stop";
    private static final int ID = 41;

    private record Job(Recording recording, Task task) {}

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Long, Job> jobs = new TreeMap<>();
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private int loading;

    static void start(Context context) {
        context.startForegroundService(new Intent(context, RecordingService.class));
    }

    protected void attachBaseContext(Context base) {
        super.attachBaseContext(new LocalizedContext(base, () -> Language.settings(base)));
    }

    private Kadr app() {
        return (Kadr) getApplication();
    }

    public IBinder onBind(Intent intent) {
        return null;
    }

    @SuppressWarnings("deprecation") // The other mode only works while the screen is on.
    public void onCreate() {
        super.onCreate();
        getSystemService(NotificationManager.class)
                .createNotificationChannel(
                        new NotificationChannel(
                                CHANNEL,
                                getString(R.string.record_title),
                                NotificationManager.IMPORTANCE_LOW));
        wake =
                getSystemService(PowerManager.class)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Kadr:Recording");
        wake.setReferenceCounted(false);
        wifi =
                getApplicationContext()
                        .getSystemService(WifiManager.class)
                        .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Kadr:Recording");
        wifi.setReferenceCounted(false);
    }

    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(ID, notification());
        } catch (IllegalStateException forbidden) {
            // Android 12 and later, if it has started the service again by itself.
            app().recordings.interrupted();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && STOP.equals(intent.getAction()))
            for (Job job : jobs.values()) job.task().cancel();
        loading++;
        // The notification depends on what is locked.
        app().iptv.parental.load(() -> {});
        app().iptv.<List<Recording>>recordings(
                RecordingStore::running,
                List.of(),
                running -> {
                    loading--;
                    for (Recording each : running) if (!jobs.containsKey(each.id())) record(each);
                    changed();
                });
        return START_STICKY;
    }

    private void record(Recording recording) {
        Task task = new Task();
        Kadr app = app();
        String folder = app.settings.get(IptvPreferences.RECORD_FOLDER);
        int limit = app.settings.get(IptvPreferences.LIMIT);
        RecordingRun run =
                new RecordingRun(
                        (attempt, current) -> open(recording, attempt, limit, current),
                        new RecordingShelf(app, recording, folder),
                        (running, bytes) ->
                                app.recordings.progress(recording.id(), running, bytes),
                        System::currentTimeMillis,
                        recording::until);
        jobs.put(recording.id(), new Job(recording, task));
        app.recordings.running(recording, run, task);
        new Thread(() -> run(recording, run, task), "recording-" + recording.id()).start();
    }

    private void run(Recording recording, RecordingRun run, Task task) {
        IptvException.Reason failure;
        Kadr app = app();
        try {
            failure = run.run(task);
        } catch (RuntimeException unexpected) {
            // Its message could contain an address.
            android.util.Log.w("Kadr", "Recording: " + unexpected.getClass().getSimpleName());
            failure = IptvException.Reason.STORAGE;
        }
        // There may be parts from before a restart.
        if (failure == IptvException.Reason.EMPTY && !recording.parts().isEmpty()) failure = null;
        boolean stopped = failure == IptvException.Reason.CANCELLED;
        IptvException.Reason reason = stopped ? null : failure;
        try {
            // Not if the service was ended, because then the recording goes on later.
            if (!stopped || app.recordings.wanted(recording.id()))
                app.iptv.recordings().finish(recording.id(), reason);
        } catch (RuntimeException closed) {
            android.util.Log.w("Kadr", "Recording: " + closed.getClass().getSimpleName());
        }
        handler.post(() -> finished(recording, reason));
    }

    private StreamCopy.Access open(Recording recording, int attempt, int limit, Task task)
            throws IptvException {
        Kadr app = app();
        LiveBuffer shared = app.buffer;
        if (shared != null && shared.of(recording.source(), recording.key())) {
            String address = shared.address(shared.at(Long.MAX_VALUE));
            return new StreamCopy.Access(new Http(), new Stream(address), 0);
        }
        IptvPlayable found =
                app.iptv.reach(recording.source(), recording.key(), attempt, limit, task);
        // Somebody else has to stop first. The next attempt follows by itself.
        if (!app.recordings.enter(recording.id(), found.source(), found.connections()))
            throw new IptvException(IptvException.Reason.BLOCKED);
        String address =
                Protocols.relayed(found.stream().address(), found.options().udpxy());
        return new StreamCopy.Access(
                app.iptv.http(found), found.stream().withAddress(address), limit);
    }

    private void finished(Recording recording, IptvException.Reason failure) {
        jobs.remove(recording.id());
        app().recordings.finished(recording, failure);
        changed();
    }

    private void changed() {
        if (jobs.isEmpty() && loading == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        if (!jobs.isEmpty()) {
            long longest = 0;
            for (Job job : jobs.values()) longest = Math.max(longest, job.recording().until());
            wake.acquire(Math.max(1000, longest - System.currentTimeMillis() + 60_000));
            if (!wifi.isHeld()) wifi.acquire();
        }
        getSystemService(NotificationManager.class).notify(ID, notification());
    }

    private Notification notification() {
        List<String> lines = new ArrayList<>();
        for (Job job : jobs.values())
            if (!app().iptv.parental.protects(job.recording().name()))
                lines.add(
                        getString(
                                R.string.record_until,
                                job.recording().title(),
                                job.recording().channel(),
                                Texts.clock(this, job.recording().until())));
        Notification.Builder builder =
                new Notification.Builder(this, CHANNEL)
                        .setSmallIcon(R.drawable.ic_record)
                        .setContentTitle(getString(R.string.record_running))
                        .setContentText(String.join(", ", lines))
                        .setStyle(
                                new Notification.BigTextStyle()
                                        .bigText(String.join("\n", lines)))
                        .setOnlyAlertOnce(true)
                        .setOngoing(true)
                        .setContentIntent(RecordingsActivity.tap(this));
        if (jobs.size() == 1)
            builder.addAction(
                    new Notification.Action.Builder(
                                    null,
                                    getString(R.string.record_stop),
                                    PendingIntent.getService(
                                            this,
                                            1,
                                            new Intent(this, RecordingService.class)
                                                    .setAction(STOP),
                                            PendingIntent.FLAG_IMMUTABLE))
                            .build());
        return builder.build();
    }

    public void onDestroy() {
        for (Job job : jobs.values()) {
            app().recordings.suspend(job.recording().id());
            job.task().cancel();
        }
        if (wake.isHeld()) wake.release();
        if (wifi.isHeld()) wifi.release();
        super.onDestroy();
    }
}
