package dev.kadr;

import android.content.Context;

/** For managers that Android keeps, together with the context they were asked from. */
final class SystemServices {
    private SystemServices() {}

    /**
     * Asks the application instead of a screen or service, which could otherwise never be freed:
     * ConnectivityManager is a single object, and since Android 14 the system holds UiModeManager.
     */
    static <T> T lasting(Context context, Class<T> type) {
        Context application = context.getApplicationContext();
        // There is none yet while the application itself is being set up.
        return (application == null ? context : application).getSystemService(type);
    }
}
