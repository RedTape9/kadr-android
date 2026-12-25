package dev.kadr;

import android.app.*;
import android.content.Intent;
import android.os.*;
import android.view.*;

/** Covers every screen until the app is unlocked, and watches when it goes to the background. */
final class AppLock implements Application.ActivityLifecycleCallbacks {
    private final Kadr app;
    private final LockTimer timer = new LockTimer();
    private int visible;

    AppLock(Kadr app) {
        this.app = app;
    }

    boolean locked() {
        return app.settings.get(LockPreferences.APP) && app.pin.exists() && timer.locked();
    }

    void unlock() {
        timer.unlock();
    }

    @Override
    public void onActivityCreated(Activity activity, Bundle state) {
        hidePreview(activity);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (visible++ == 0) {
            timer.shown(
                    SystemClock.elapsedRealtime(),
                    app.settings.get(LockPreferences.DELAY) * 1000L);
            app.privacy.returned();
        }
        hidePreview(activity);
        if (activity instanceof LockActivity) return;
        boolean locked = locked();
        // Android makes the window itself visible again after this.
        activity.findViewById(android.R.id.content)
                .setVisibility(locked ? View.INVISIBLE : View.VISIBLE);
        if (locked)
            activity.startActivity(
                    new Intent(activity, LockActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
    }

    @Override
    public void onActivityStopped(Activity activity) {
        if (--visible > 0 || activity.isChangingConfigurations()) return;
        // Without a lock the app counts as opened, so that switching it on takes effect later.
        if (!locked()) timer.unlock();
        timer.hidden(SystemClock.elapsedRealtime());
        app.privacy.lock();
        app.iptv.parental.lock();
    }

    private void hidePreview(Activity activity) {
        boolean hide = app.settings.get(LockPreferences.RECENTS);
        if (activity instanceof PrivateActivity) return;
        if (Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!hide);
        else secure(activity.getWindow(), hide);
    }

    static void secure(Window window, boolean on) {
        int flag = WindowManager.LayoutParams.FLAG_SECURE;
        window.setFlags(on ? flag : 0, flag);
    }

    @Override
    public void onActivityResumed(Activity activity) {}

    @Override
    public void onActivityPaused(Activity activity) {}

    @Override
    public void onActivitySaveInstanceState(Activity activity, Bundle state) {}

    @Override
    public void onActivityDestroyed(Activity activity) {}
}
