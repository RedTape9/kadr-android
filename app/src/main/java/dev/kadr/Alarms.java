package dev.kadr;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** The one alarm of the app at the system. */
final class Alarms {
    private final Context context;
    private final AlarmManager manager;

    Alarms(Context context) {
        this.context = context;
        manager = context.getSystemService(AlarmManager.class);
    }

    /** Whether the user lets the app ring at the exact minute. */
    boolean exact() {
        return Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms();
    }

    /**
     * @param time in milliseconds since 1970, or 0 for no alarm
     */
    void set(long time) {
        PendingIntent ring =
                PendingIntent.getBroadcast(
                        context,
                        0,
                        new Intent(context, AlarmReceiver.class),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (time == 0) {
            manager.cancel(ring);
            return;
        }
        try {
            if (exact()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, ring);
                return;
            }
        } catch (SecurityException withdrawn) {
            // The permission can be taken away at any moment.
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, ring);
    }
}
