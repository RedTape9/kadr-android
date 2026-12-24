package dev.kadr;

import android.app.AlertDialog;
import android.net.Uri;

import java.io.IOException;
import java.util.concurrent.ExecutorService;

/** Turns a playlist file into a playlist of the library. */
final class PlaylistImport {
    private record Read(String name, PlaylistFile list) {}

    private final Screen screen;
    private final ExecutorService worker;

    PlaylistImport(Screen screen, ExecutorService worker) {
        this.screen = screen;
        this.worker = worker;
    }

    void read(Uri uri) {
        worker.execute(
                () -> {
                    try {
                        String file = new Documents(screen.getContentResolver()).title(uri);
                        String text = RemoteText.read(screen.getContentResolver(), uri).text();
                        PlaylistReader.Kind kind = PlaylistReader.kind(text);
                        if (kind == PlaylistReader.Kind.CHANNELS) {
                            screen.runOnUiThread(() -> ChannelLists.open(screen, uri));
                            return;
                        }
                        if (kind == PlaylistReader.Kind.HLS) throw new IOException("A stream");
                        PlaylistFile list = PlaylistReader.read(text);
                        deliver(new Read(list.name().isEmpty() ? plain(file) : list.name(), list));
                    } catch (IOException unreadable) {
                        deliver(null);
                    }
                });
    }

    private static String plain(String file) {
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    private void deliver(Read read) {
        screen.runOnUiThread(
                () ->
                        screen.app()
                                .library
                                .whenReady(
                                        () -> {
                                            if (screen.isDestroyed()) return;
                                            if (read == null)
                                                screen.toast(R.string.playlist_unreadable);
                                            else offer(read);
                                        }));
    }

    private void offer(Read read) {
        Kadr app = screen.app();
        PlaylistMatcher.Result found =
                new PlaylistMatcher(app.library, app.files).match(read.list(), "");
        if (found.uris().isEmpty()) {
            new AlertDialog.Builder(screen)
                    .setTitle(R.string.playlist_import)
                    .setMessage(R.string.playlist_import_nothing)
                    .setPositiveButton(R.string.got_it, null)
                    .show();
            return;
        }
        NameDialog.show(
                screen,
                R.string.playlist_import,
                read.name(),
                R.string.playlist_create,
                name -> {
                    // The suggested name is not checked while typing.
                    if (app.playlists.exists(name) || app.smart.exists(name)) {
                        screen.toast(R.string.playlist_name_taken);
                        offer(read);
                        return;
                    }
                    app.library.addAll(found.streams());
                    app.playlists.put(name, found.uris());
                    report(name, found);
                });
    }

    private void report(String name, PlaylistMatcher.Result found) {
        if (found.skipped() > 0)
            new AlertDialog.Builder(screen)
                    .setTitle(name)
                    .setMessage(
                            screen.getResources()
                                    .getQuantityString(
                                            R.plurals.playlist_skipped,
                                            found.skipped(),
                                            found.skipped()))
                    .setPositiveButton(
                            R.string.got_it, (d, b) -> PlaylistActivity.open(screen, name))
                    .show();
        else PlaylistActivity.open(screen, name);
    }
}
