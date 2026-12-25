package dev.kadr;

import android.annotation.TargetApi;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Build;

/** Lets the system keep the app alive while it downloads, in the way each version wants it. */
final class DownloadHost {
    static final int ID = 41;
    private static final String CHANNEL = "downloads";

    private DownloadHost() {}

    /** Only while the app is visible, because the system does not allow it otherwise. */
    static void start(Context context) {
        Kadr app = (Kadr) context.getApplicationContext();
        if (!app.downloads.folder.chosen()) return;
        if (Build.VERSION.SDK_INT >= 34) schedule(app);
        else context.startForegroundService(new Intent(context, DownloadService.class));
    }

    @TargetApi(34)
    private static void schedule(Kadr app) {
        if (app.downloads.working()) return;
        NetworkRequest.Builder network =
                // A server at home needs neither internet nor a direct connection.
                new NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN);
        if (app.settings.get(Downloads.WIFI_ONLY))
            network.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
        JobInfo job =
                new JobInfo.Builder(ID, new ComponentName(app, DownloadJob.class))
                        .setUserInitiated(true)
                        .setRequiredNetwork(network.build())
                        .setEstimatedNetworkBytes(
                                JobInfo.NETWORK_BYTES_UNKNOWN, JobInfo.NETWORK_BYTES_UNKNOWN)
                        .build();
        app.getSystemService(JobScheduler.class).schedule(job);
    }

    /**
     * @param progress null while waiting for a network
     */
    static Notification notification(Context context, Downloads.Progress progress) {
        context.getSystemService(NotificationManager.class)
                .createNotificationChannel(
                        new NotificationChannel(
                                CHANNEL,
                                context.getString(R.string.downloads),
                                NotificationManager.IMPORTANCE_LOW));
        PendingIntent open =
                PendingIntent.getActivity(
                        context,
                        0,
                        new Intent(context, DownloadsActivity.class),
                        PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder =
                new Notification.Builder(context, CHANNEL)
                        .setSmallIcon(R.drawable.ic_download)
                        .setContentTitle(context.getString(R.string.downloads))
                        .setContentIntent(open)
                        .setOnlyAlertOnce(true)
                        .setOngoing(true);
        if (progress == null) builder.setContentText(context.getString(R.string.download_waiting));
        else {
            boolean known = progress.size() > 0;
            int percent = known ? (int) (100 * progress.done() / progress.size()) : 0;
            // Titles are nobody's business while the app is locked.
            Kadr app = (Kadr) context.getApplicationContext();
            if (!app.settings.get(LockPreferences.APP)) builder.setContentText(progress.title());
            builder.setProgress(100, percent, !known);
        }
        return builder.build();
    }
}
