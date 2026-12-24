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

    void forget(String uri) {
        lists.forget(uri);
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
        AlertDialog.Builder dialog = new AlertDialog.Builder(screen).setTitle("Плейлисты");
        if (names.isEmpty())
            dialog.setMessage("Удерживайте видео в медиатеке и выберите «Добавить в плейлист».")
                    .setPositiveButton("Понятно", null);
        else dialog.setItems(names.toArray(new String[0]), (d, i) -> open(names.get(i)));
        dialog.show();
    }

    private void open(String name) {
        List<String> queue = lists.items(name);
        String[] titles =
                queue.stream()
                        .map(uri -> screen.app().library.get(uri).title())
                        .toArray(String[]::new);
        AlertDialog dialog =
                new AlertDialog.Builder(screen)
                        .setTitle(name)
                        .setItems(titles, (d, i) -> screen.play(queue.get(i), queue))
                        .setPositiveButton("С начала", (d, i) -> screen.play(queue.get(0), queue))
                        .setNeutralButton(
                                "Перемешать",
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
                                    .setMessage("Убрать из плейлиста?")
                                    .setPositiveButton(
                                            "Убрать",
                                            (d, button) -> {
                                                lists.remove(name, queue.get(index));
                                                dialog.dismiss();
                                                if (!lists.items(name).isEmpty()) open(name);
                                            })
                                    .setNegativeButton("Отмена", null)
                                    .show();
                            return true;
                        });
    }

    void add(String uri) {
        List<String> names = lists.names();
        names.add(0, "＋  Новый плейлист");
        new AlertDialog.Builder(screen)
                .setTitle("Добавить в плейлист")
                .setItems(
                        names.toArray(new String[0]),
                        (d, i) -> {
                            if (i != 0) {
                                append(names.get(i), uri);
                                return;
                            }
                            EditText input = new EditText(screen);
                            input.setHint("Название");
                            input.setSingleLine();
                            new AlertDialog.Builder(screen)
                                    .setTitle("Новый плейлист")
                                    .setView(input)
                                    .setPositiveButton(
                                            "Создать",
                                            (dialog, button) ->
                                                    append(input.getText().toString(), uri))
                                    .setNegativeButton("Отмена", null)
                                    .show();
                        })
                .show();
    }

    private void append(String name, String uri) {
        if (name.trim().isEmpty()) {
            screen.toast("Введите название");
            return;
        }
        lists.add(name, uri);
        screen.toast("В плейлисте • " + name.trim());
    }
}
