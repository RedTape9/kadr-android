package dev.kadr;

import android.app.AlertDialog;
import android.widget.EditText;

import java.util.*;

final class PlaylistDialogs {
    private final LibraryActivity screen;
    private final Playlists lists;

    PlaylistDialogs(LibraryActivity screen) {
        this.screen = screen;
        lists = screen.app().playlists;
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
        List<String> names = lists.names();
        AlertDialog.Builder dialog = new AlertDialog.Builder(screen).setTitle(R.string.playlists);
        if (names.isEmpty())
            dialog.setMessage(R.string.playlists_hint)
                    .setPositiveButton(R.string.got_it, null);
        else dialog.setItems(names.toArray(new String[0]), (d, i) -> open(names.get(i)));
        dialog.show();
    }

    private void open(String name) {
        List<String> queue = lists.items(name);
        String[] titles =
                queue.stream()
                        .map(uri -> Texts.title(screen, screen.app().library.get(uri)))
                        .toArray(String[]::new);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(name)
                        .setItems(titles, (d, i) -> screen.play(queue.get(i), queue))
                        .setPositiveButton(
                                R.string.playlist_play,
                                (d, i) -> screen.play(queue.get(0), queue))
                        .setNeutralButton(
                                R.string.playlist_shuffle,
                                (d, i) -> {
                                    Collections.shuffle(queue);
                                    screen.play(queue.get(0), queue);
                                })
                        .show();
        dialog.getListView()
                .setOnItemLongClickListener(
                        (parent, v, index, id) -> {
                            new AlertDialog.Builder(screen)
                                    .setTitle(titles[index])
                                    .setMessage(R.string.playlist_remove)
                                    .setPositiveButton(
                                            R.string.remove,
                                            (d, button) -> {
                                                lists.remove(name, queue.get(index));
                                                dialog.dismiss();
                                                if (!lists.items(name).isEmpty()) open(name);
                                            })
                                    .setNegativeButton(R.string.cancel, null)
                                    .show();
                            return true;
                        });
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
                            if (i != 0) {
                                append(names.get(i), uris, done);
                                return;
                            }
                            EditText input = new EditText(screen);
                            input.setHint(R.string.playlist_name);
                            input.setSingleLine();
                            new AlertDialog.Builder(screen)
                                    .setTitle(R.string.playlist_new)
                                    .setView(input)
                                    .setPositiveButton(
                                            R.string.playlist_create,
                                            (dialog, button) ->
                                                    append(
                                                            input.getText().toString(),
                                                            uris,
                                                            done))
                                    .setNegativeButton(R.string.cancel, null)
                                    .show();
                        })
                .show();
    }

    private void append(String name, List<String> uris, Runnable done) {
        if (name.trim().isEmpty()) {
            screen.toast(R.string.playlist_name_missing);
            return;
        }
        for (String uri : uris) lists.add(name, uri);
        done.run();
        screen.toast(screen.getString(R.string.playlist_added, name.trim()));
    }
}
