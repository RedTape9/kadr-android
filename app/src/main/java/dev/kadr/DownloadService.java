package dev.kadr;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.*;
import android.os.*;

/** Downloads up to Android 13. Waits by itself for a network that may be used. */
public final class DownloadService extends Service {
    private static final long LONGEST = 60 * 60 * 1000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = this::show;
    private final Runnable settingsChanged = this::apply;
    private Downloads downloads;
    private Settings settings;
    private PowerManager.WakeLock wake;
    private boolean started, connected, metered;

    private final ConnectivityManager.NetworkCallback network =
            new ConnectivityManager.NetworkCallback() {
                @Override
                public void onCapabilitiesChanged(android.net.Network used, NetworkCapabilities can) {
                    connected = true;
                    metered = !can.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
                    apply();
                }

                @Override
                public void onLost(android.net.Network used) {
                    connected = false;
                    apply();
                }
            };

    protected void attachBaseContext(Context base) {
        super.attachBaseContext(new LocalizedContext(base, () -> Language.settings(base)));
    }

    public IBinder onBind(Intent intent) {
        return null;
    }

    public void onCreate() {
        super.onCreate();
        Kadr app = (Kadr) getApplication();
        downloads = app.downloads;
        settings = app.settings;
        wake =
                getSystemService(PowerManager.class)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Kadr:Downloads");
        wake.setReferenceCounted(false);
    }

    public int onStartCommand(Intent intent, int flags, int id) {
        show();
        if (started) apply();
        else {
            started = true;
            downloads.watch(update);
            settings.listen(settingsChanged);
            SystemServices.lasting(this, ConnectivityManager.class)
                    .registerDefaultNetworkCallback(network, handler);
        }
        return START_NOT_STICKY;
    }

    private boolean allowed() {
        return connected && !(metered && settings.get(Downloads.WIFI_ONLY));
    }

    private void apply() {
        if (allowed()) {
            if (downloads.working()) return;
            wake.acquire(LONGEST);
            downloads.start(this::stopped);
        } else {
            downloads.stop();
            show();
        }
    }

    private void stopped() {
        if (wake.isHeld()) wake.release();
        if (allowed()) stopSelf();
    }

    private void show() {
        Notification notification = DownloadHost.notification(this, downloads.progress());
        if (downloads.progress() != null) wake.acquire(LONGEST);
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(
                    DownloadHost.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(DownloadHost.ID, notification);
    }

    public void onDestroy() {
        if (started) {
            downloads.unwatch(update);
            settings.unlisten(settingsChanged);
            SystemServices.lasting(this, ConnectivityManager.class)
                    .unregisterNetworkCallback(network);
        }
        connected = false;
        downloads.stop();
        if (wake.isHeld()) wake.release();
        super.onDestroy();
    }
}
