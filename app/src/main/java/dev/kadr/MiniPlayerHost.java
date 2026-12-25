package dev.kadr;

import android.app.*;
import android.os.Bundle;

/** Shows the {@link MiniPlayer} on every screen where people look for something else to watch. */
final class MiniPlayerHost implements Application.ActivityLifecycleCallbacks {
    private final Kadr app;
    private MiniPlayer shown;

    MiniPlayerHost(Kadr app) {
        this.app = app;
    }

    private static boolean suits(Activity activity) {
        return activity instanceof Screen
                && !(activity instanceof PlayerActivity)
                && !(activity instanceof MultiActivity);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (!suits(activity) || app.player == null || !app.player.mini) return;
        if (shown != null) shown.remove();
        shown = new MiniPlayer((Screen) activity, app.player);
    }

    @Override
    public void onActivityStopped(Activity activity) {
        if (shown == null || shown.screen != activity) return;
        shown.remove();
        shown = null;
        // Neither the player nor another of our screens has taken over.
        if (app.player != null && app.player.mini && !app.player.continues()) app.player.pause();
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle state) {}

    @Override
    public void onActivityResumed(Activity activity) {}

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    @Override
    public void onActivityDestroyed(Activity activity) {}
}
