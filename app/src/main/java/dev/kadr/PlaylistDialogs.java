package dev.kadr;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.widget.EditText;

import org.json.*;

import java.util.*;

final class PlaylistDialogs {
    private final LibraryActivity screen;
    private final SharedPreferences preferences;
    private final Map<String, List<String>> saved = new HashMap<>();
    private final Playlists lists = new Playlists(saved);

    PlaylistDialogs(LibraryActivity screen) {
        this.screen = screen;
        preferences = screen.getSharedPreferences("playlists", 0);
        preferences
                .getAll()
                .forEach(
                        (name, raw) -> {
                            try {
                                JSONArray entries = new JSONArray((String) raw);
                                for (int i = 0; i < entries.length(); i++) {
                                    String uri = entries.getString(i);
                                    if (screen.app().library.get(uri) != null) lists.add(name, uri);
                                }
                            } catch (JSONException e) {
                                android.util.Log.w("Kadr", "Invalid playlist", e);
                            }
                        });
    }

    private void save() {
        SharedPreferences.Editor edit = preferences.edit().clear();
        saved.forEach((name, uris) -> edit.putString(name, new JSONArray(uris).toString()));
        edit.apply();
    }

    void forget(String uri) {
        lists.forget(uri);
        save();
    }

    void browse() {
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
                                                save();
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
        save();
        screen.toast("В плейлисте • " + name.trim());
    }
}
