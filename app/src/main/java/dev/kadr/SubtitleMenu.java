package dev.kadr;

import android.content.Intent;
import android.net.Uri;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Subtitle tracks and files. */
final class SubtitleMenu extends PlayerMenu {
    static final int FILE = 75;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final DelayMenu delay;
    private String subtitleFor;

    SubtitleMenu(PlayerActivity screen) {
        super(screen);
        delay = new DelayMenu(screen);
    }

    void close() {
        worker.shutdownNow();
    }

    void show() {
        List<Row> rows = new ArrayList<>();
        rows.add(row(R.string.subtitles_open, this::open));
        rows.add(row(R.string.subtitles_delay, () -> delay.show(true)));
        rows.addAll(new TrackRows(screen).of(Track.Kind.SUBTITLE));
        choose(text(R.string.subtitles), rows);
    }

    private void open() {
        subtitleFor = session().current();
        screen.startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*"),
                FILE);
    }

    void add(Uri uri) {
        worker.execute(
                () -> {
                    try {
                        File file = copy(uri);
                        screen.runOnUiThread(() -> attach(file));
                    } catch (IOException | RuntimeException bad) {
                        screen.runOnUiThread(() -> screen.toast(R.string.subtitles_unreadable));
                    }
                });
    }

    private File copy(Uri uri) throws IOException {
        String name = new Documents(screen.getContentResolver()).title(uri);
        File file =
                File.createTempFile("captions-", Controls.suffix(name), screen.getCacheDir());
        try (InputStream in = screen.getContentResolver().openInputStream(uri);
                OutputStream out = new FileOutputStream(file)) {
            if (in == null) throw new IOException();
            Controls.copySubtitle(in, out);
        }
        return file;
    }

    private void attach(File file) {
        if (screen.isDestroyed() || !screen.ready()) return;
        if (!session().current().equals(subtitleFor)) return;
        boolean ok = engine().addSubtitles(Uri.fromFile(file).toString());
        screen.toast(ok ? R.string.subtitles_added : R.string.subtitles_failed);
    }
}
