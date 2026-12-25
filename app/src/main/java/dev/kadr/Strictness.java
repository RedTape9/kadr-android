package dev.kadr;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.StrictMode;

/** Debug builds log slow work on the main thread and whatever was not closed. */
final class Strictness {
    private Strictness() {}

    static void apply(Context context) {
        if ((context.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0) return;
        StrictMode.setThreadPolicy(
                new StrictMode.ThreadPolicy.Builder()
                        .detectDiskReads()
                        .detectDiskWrites()
                        .detectNetwork()
                        .penaltyLog()
                        .build());
        // Nothing that would log addresses of files.
        StrictMode.setVmPolicy(
                new StrictMode.VmPolicy.Builder()
                        .detectActivityLeaks()
                        .detectLeakedClosableObjects()
                        .detectLeakedRegistrationObjects()
                        .detectLeakedSqlLiteObjects()
                        .penaltyLog()
                        .build());
    }
}
