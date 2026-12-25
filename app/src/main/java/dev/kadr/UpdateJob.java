package dev.kadr;

import android.app.job.*;
import android.content.ComponentName;
import android.content.Context;
import android.net.ConnectivityManager;

import dev.kadr.iptv.Task;

import java.util.List;

/** Lets the system update IPTV sources and programme guides when it suits the battery. */
public final class UpdateJob extends JobService {
    private static final int ID = 38;
    private static final long HOUR = 3_600_000;
    private Task task;

    /** Plans the job for these sources. Has no effect if nothing changes. */
    static void plan(Context context, List<IptvSourceInfo> sources) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        int hours = 0;
        boolean wifiOnly = true;
        for (IptvSourceInfo source : sources) {
            int each = source.options().refreshHours();
            if (!source.enabled() || !source.type().updatable() || each == 0) continue;
            hours = hours == 0 ? each : Math.min(hours, each);
            wifiOnly &= source.options().wifiOnly();
        }
        if (hours == 0) {
            scheduler.cancel(ID);
            return;
        }
        JobInfo job =
                new JobInfo.Builder(ID, new ComponentName(context, UpdateJob.class))
                        .setPeriodic(hours * HOUR)
                        .setRequiredNetworkType(
                                wifiOnly ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .build();
        // Planning the same job again would start its period anew.
        JobInfo planned = scheduler.getPendingJob(ID);
        if (planned == null
                || planned.getIntervalMillis() != job.getIntervalMillis()
                || planned.getNetworkType() != job.getNetworkType()) scheduler.schedule(job);
    }

    public boolean onStartJob(JobParameters parameters) {
        boolean metered =
                SystemServices.lasting(this, ConnectivityManager.class).isActiveNetworkMetered();
        task =
                ((Kadr) getApplication())
                        .iptv.updateDue(metered, () -> jobFinished(parameters, false));
        return true;
    }

    public boolean onStopJob(JobParameters parameters) {
        if (task != null) task.cancel();
        return true;
    }
}
