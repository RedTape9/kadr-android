package dev.kadr;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * An appointment may be due, or the alarm was lost: the system forgets it when it restarts, when
 * the app is updated and when the permission for exact alarms changes.
 */
public final class AlarmReceiver extends BroadcastReceiver {
    @Override
    @android.annotation.SuppressLint("UnsafeProtectedBroadcastReceiver") // Every message is fine.
    public void onReceive(Context context, Intent intent) {
        PendingResult result = goAsync();
        // Not if it was called directly, as in tests.
        Runnable done = result == null ? () -> {} : result::finish;
        Kadr app = (Kadr) context.getApplicationContext();
        app.recordings.resume();
        app.planner.check(done);
    }
}
