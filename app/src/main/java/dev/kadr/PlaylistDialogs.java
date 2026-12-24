package dev.kadr;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;

import java.util.*;
import java.util.concurrent.ExecutorService;

/** Lists the playlists and fills them from the library. */
final class PlaylistDialogs {
    private static final int IMPORT = 3;
    private final LibraryActivity screen;
    private final Playlists lists;
    private final SmartPlaylists smart;
    private final ExecutorService worker = Workers.single();

    PlaylistDialogs(LibraryActivity screen) {
        this.screen = screen;
        lists = screen.app().playlists;
        smart = screen.app().smart;
    }

    void close() {
        worker.shutdownNow();
    }

    void browse() {
        screen.app()
                .library
                .whenReady(
                        () -> {
                            if (!screen.isDestroyed()) show();
                        });
    }

    private void show() {
        List<String> names = new ArrayList<>(lists.names());
        List<String> rows = new ArrayList<>(names);
        for (String name : smart.names()) {
            names.add(name);
            rows.add(screen.getString(R.string.playlist_dynamic_row, name));
        }
        AlertDialog.Builder dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(R.string.playlists)
                        .setNeutralButton(R.string.playlist_import, (d, i) -> choose())
                        .setPositiveButton(
                                R.string.playlist_dynamic,
                                (d, i) -> edit(Filter.NONE.with(Filter.Progress.UNSEEN)));
        if (names.isEmpty()) dialog.setMessage(R.string.playlists_hint);
        else
            dialog.setItems(
                    rows.toArray(new String[0]),
                    (d, i) -> PlaylistActivity.open(screen, names.get(i)));
        dialog.show();
    }

    private void edit(Filter rule) {
        FilterDialog.show(screen, rule, changed -> {}, this::create);
    }

    /** Asks for the name of a new dynamic playlist. */
    void create(Filter rule) {
        NameDialog.show(
                screen,
                R.string.playlist_dynamic,
                "",
                R.string.playlist_create,
                name -> {
                    smart.put(name, rule);
                    PlaylistActivity.open(screen, name);
                });
    }

    private void choose() {
        try {
            screen.startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*"),
                    IMPORT);
        } catch (ActivityNotFoundException none) {
            screen.toast(R.string.files_unreadable);
        }
    }

    void result(int request, int result, Intent data) {
        if (request == IMPORT
                && result == Activity.RESULT_OK
                && data != null
                && data.getData() != null) new PlaylistImport(screen, worker).read(data.getData());
    }

    /** Asks for a playlist and adds the videos to it. */
    void add(List<String> uris, Runnable done) {
        List<String> names = lists.names();
        names.add(0, "＋  " + screen.getString(R.string.playlist_new));
        new AlertDialog.Builder(screen)
                .setTitle(R.string.playlist_add)
                .setItems(
                        names.toArray(new String[0]),
                        (d, i) -> {
                            if (i > 0) append(names.get(i), uris, done);
                            else
                                NameDialog.show(
                                        screen,
                                        R.string.playlist_new,
                                        "",
                                        R.string.playlist_create,
                                        name -> append(name, uris, done));
                        })
                .show();
    }

    private void append(String name, List<String> uris, Runnable done) {
        for (String uri : uris) lists.add(name, uri);
        done.run();
        screen.toast(screen.getString(R.string.playlist_added, name));
    }
}
