package dev.kadr;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

/** Knows the screen the user is looking at. */
final class FrontScreen implements Application.ActivityLifecycleCallbacks {
    Screen current;

    public void onActivityResumed(Activity activity) {
        current = activity instanceof Screen screen ? screen : null;
    }

    public void onActivityPaused(Activity activity) {
        if (activity == current) current = null;
    }

    public void onActivityCreated(Activity activity, Bundle state) {}

    public void onActivityStarted(Activity activity) {}

    public void onActivityStopped(Activity activity) {}

    public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    public void onActivityDestroyed(Activity activity) {}
}
