package dev.kadr;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.os.Build;
import android.view.View;

/** What is different on a television, which is watched from afar and cuts off the edges. */
final class Tv {
    /** Letters are this much larger. */
    static final float TEXT = 1.2f;

    private static final float OVERSCAN = .05f;

    private Tv() {}

    static boolean is(Context context) {
        int type = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_TYPE_MASK;
        PackageManager device = context.getPackageManager();
        return type == Configuration.UI_MODE_TYPE_TELEVISION
                || SystemServices.lasting(context, UiModeManager.class).getCurrentModeType()
                        == Configuration.UI_MODE_TYPE_TELEVISION
                || device.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                || device.hasSystemFeature("amazon.hardware.fire_tv");
    }

    /** Adds larger letters to a change of configuration, which may be null. */
    static Configuration enlarge(Context base, Configuration override) {
        if (!is(base)) return override;
        Configuration result = override;
        if (result == null) result = new Configuration();
        result.fontScale = base.getResources().getConfiguration().fontScale * TEXT;
        return result;
    }

    /** Keeps everything inside the part that every television shows. */
    static void pad(View view, int left, int top, int right, int bottom) {
        var screen = view.getResources().getDisplayMetrics();
        int x = Math.round(screen.widthPixels * OVERSCAN);
        int y = Math.round(screen.heightPixels * OVERSCAN);
        view.setPadding(
                Math.max(left, x), Math.max(top, y), Math.max(right, x), Math.max(bottom, y));
    }

    /** Since Android 10 no app may open by itself after the device has started. */
    static boolean autostarts() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q;
    }
}
