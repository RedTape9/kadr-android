package dev.kadr;

import android.content.*;

import java.util.List;

/** Continues with the channel seen last, if the user wants that when the app or device starts. */
public final class LastChannel extends BroadcastReceiver {
    private static final String BOOT = "boot";

    /** Opens the player with it; does nothing if none was watched yet. */
    static void open(Screen screen) {
        IptvFilter watched = IptvFilter.of(IptvKind.CHANNEL).watched();
        screen.app()
                .iptv
                .read(
                        catalog -> {
                            List<IptvEntry> last = catalog.page(watched, 0, 1);
                            if (last.isEmpty()) return null;
                            IptvFilter all = IptvFilter.of(IptvKind.CHANNEL);
                            return new LiveRequest(
                                    all, catalog.place(all, last.get(0)), last.get(0));
                        },
                        null,
                        last -> {
                            if (last != null && !screen.isDestroyed()) LiveLayer.open(screen, last);
                        });
    }

    /** The app has been opened from the home screen or by {@link #onReceive}. */
    static void start(LibraryActivity screen) {
        Intent intent = screen.getIntent();
        boolean home = Intent.ACTION_MAIN.equals(intent.getAction());
        if (home && screen.app().settings.get(IptvPreferences.START)
                || intent.getBooleanExtra(BOOT, false)) open(screen);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || !Tv.autostarts()
                || !Language.settings(context).get(IptvPreferences.BOOT)) return;
        context.startActivity(
                new Intent(context, LibraryActivity.class)
                        .putExtra(BOOT, true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
