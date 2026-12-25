package dev.kadr;

import android.annotation.TargetApi;
import android.app.job.*;
import android.content.Context;

/** Downloads from Android 14 on. The system waits for a suitable network and stops without one. */
@TargetApi(34)
public final class DownloadJob extends JobService {
    private JobParameters running;
    private Downloads downloads;
    private Settings settings;
    private boolean wifiOnly;
    private final Runnable update = this::show;
    private final Runnable settingsChanged = this::apply;

    protected void attachBaseContext(Context base) {
        super.attachBaseContext(new LocalizedContext(base, () -> Language.settings(base)));
    }

    public boolean onStartJob(JobParameters parameters) {
        running = parameters;
        downloads = ((Kadr) getApplication()).downloads;
        show();
        settings = ((Kadr) getApplication()).settings;
        wifiOnly = settings.get(Downloads.WIFI_ONLY);
        settings.listen(settingsChanged);
        downloads.watch(update);
        downloads.start(
                () -> {
                    downloads.unwatch(update);
                    settings.unlisten(settingsChanged);
                    if (running == parameters) jobFinished(parameters, false);
                    running = null;
                });
        return running != null;
    }

    private void show() {
        if (running != null)
            setNotification(
                    running,
                    DownloadHost.ID,
                    DownloadHost.notification(this, downloads.progress()),
                    JOB_END_NOTIFICATION_POLICY_REMOVE);
    }

    /** A job keeps the network it was planned for, so another rule needs another job. */
    private void apply() {
        if (wifiOnly == settings.get(Downloads.WIFI_ONLY)) return;
        downloads.stop();
        DownloadHost.start(this);
    }

    /** What is left goes on as soon as there is a network again. */
    public boolean onStopJob(JobParameters parameters) {
        // The user has stopped it in the system's task manager.
        boolean wanted = parameters.getStopReason() != JobParameters.STOP_REASON_USER;
        running = null;
        downloads.stop();
        return wanted;
    }
}
