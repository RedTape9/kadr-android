package dev.kadr;

import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.*;

import dev.kadr.iptv.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.Executor;

/** Tells once about a newer version and links to its page. Kadr never installs anything itself. */
final class UpdateNotice {
    interface Feed {
        String read() throws IOException;
    }

    private static final int LARGEST = 1 << 20;
    private final Kadr app;
    private final Feed feed;
    private final Updates updates;
    private final Executor worker = Workers.single();
    private final Handler main = new Handler(Looper.getMainLooper());

    UpdateNotice(Kadr app, Feed feed) {
        this.app = app;
        this.feed = feed;
        updates = new Updates(app.settings, new PreferenceStore(app, "updates"), installed(app));
    }

    static String installed(Context context) {
        try {
            return context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0)
                    .versionName;
        } catch (PackageManager.NameNotFoundException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String fetch() throws IOException {
        // GitHub leaves out the packing only if asked to.
        Map<String, String> headers = Map.of("Accept-Encoding", "identity");
        try (InputStream in =
                new Http(10_000, 10_000).open(Updates.FEED, headers, LARGEST, new Task())) {
            return new String(RemoteText.bytes(in, LARGEST), StandardCharsets.UTF_8);
        }
    }

    /** Asks if it is time to and shows what is new on the library, but nowhere else. */
    void check() {
        if (!updates.due(System.currentTimeMillis())) {
            main.post(this::show);
            return;
        }
        worker.execute(
                () -> {
                    try {
                        String answer = feed.read();
                        main.post(
                                () -> {
                                    updates.answer(answer);
                                    show();
                                });
                    } catch (IOException | RuntimeException unreachable) {
                        // Tomorrow is another day.
                    }
                });
    }

    private void show() {
        if (!(app.front() instanceof LibraryActivity screen)) return;
        String version = updates.news();
        if (version == null) return;
        new AlertDialog.Builder(screen)
                .setTitle(screen.getString(R.string.update_available, version))
                .setMessage(R.string.update_hint)
                .setNegativeButton(R.string.update_later, null)
                .setPositiveButton(
                        R.string.update_open,
                        (d, b) -> WebPage.open(screen, Updates.page(version)))
                .show();
    }

    /** Null unless there is a newer version. */
    String available(Context context) {
        String version = updates.available();
        return version == null ? null : context.getString(R.string.update_available, version);
    }

    String page() {
        String version = updates.available();
        return version == null ? Updates.RELEASES : Updates.page(version);
    }
}
