package dev.kadr;

import static org.videolan.libvlc.MediaPlayer.ScaleType.*;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;

import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntConsumer;

final class PlayerMenus {
    static final int SUBTITLE = 75;
    private final PlayerActivity screen;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private String subtitleFor;

    PlayerMenus(PlayerActivity screen) {
        this.screen = screen;
    }

    void close() {
        worker.shutdownNow();
    }

    private PlaybackService service() {
        return screen.service;
    }

    private Session session() {
        return service().session;
    }

    private Playback policy() {
        return session().policy();
    }

    private MediaPlayer player() {
        return service().engine.player;
    }

    private void choose(String title, String[] rows, IntConsumer select) {
        new AlertDialog.Builder(screen)
                .setTitle(title)
                .setItems(
                        rows,
                        (dialog, i) -> {
                            if (screen.ready()) select.accept(i);
                        })
                .setOnDismissListener(dialog -> screen.hideLater())
                .show();
    }

    void queue() {
        List<String> uris = new ArrayList<>(policy().queue());
        String[] names = new String[uris.size()];
        for (int i = 0; i < names.length; i++) {
            Video entry = screen.app().library.get(uris.get(i));
            names[i] =
                    (uris.get(i).equals(session().current()) ? "▶  " : "")
                            + (entry == null ? "Видео" : entry.title());
        }
        choose("Очередь  ·  " + names.length, names, i -> session().select(uris.get(i)));
    }

    void speed() {
        float[] rates = {.25f, .5f, .75f, .9f, 1, 1.1f, 1.25f, 1.5f, 1.75f, 2, 2.5f, 3, 4};
        String[] labels = new String[rates.length];
        for (int i = 0; i < rates.length; i++) labels[i] = rates[i] + "×";
        choose(
                "Скорость",
                labels,
                i -> {
                    service().engine.speed = Playback.speed(rates[i]);
                    player().setRate(service().engine.speed);
                    service().changed();
                });
    }

    void scale() {
        MediaPlayer.ScaleType[] values = {
            SURFACE_BEST_FIT,
            SURFACE_FIT_SCREEN,
            SURFACE_FILL,
            SURFACE_16_9,
            SURFACE_4_3,
            SURFACE_235_1,
            SURFACE_ORIGINAL
        };
        choose(
                "Масштаб",
                new String[] {
                    "Вписать",
                    "Заполнить с обрезкой",
                    "Растянуть",
                    "16∶9",
                    "4∶3",
                    "2,35∶1",
                    "Оригинал"
                },
                i -> player().setVideoScale(values[i]));
    }

    void tracks(boolean subtitle) {
        MediaPlayer.TrackDescription[] tracks =
                subtitle ? player().getSpuTracks() : player().getAudioTracks();
        int n = tracks == null ? 0 : tracks.length;
        String[] labels = new String[n + 2];
        labels[0] = subtitle ? "Открыть файл субтитров" : "Эквалайзер";
        labels[1] = subtitle ? "Синхронизация субтитров" : "Синхронизация звука";
        int current = subtitle ? player().getSpuTrack() : player().getAudioTrack();
        for (int j = 0; j < n; j++) {
            var track = tracks[j];
            labels[j + 2] =
                    (current == track.id ? "✓  " : "")
                            + (track.id == -1 ? "Отключить" : track.name);
        }
        choose(
                subtitle ? "Субтитры" : "Звук",
                labels,
                i -> {
                    if (i == 1) delay(subtitle);
                    else if (i == 0 && subtitle) {
                        subtitleFor = session().current();
                        screen.startActivityForResult(
                                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE)
                                        .setType("*/*"),
                                SUBTITLE);
                    } else if (i == 0) equalizer();
                    else if (subtitle) player().setSpuTrack(tracks[i - 2].id);
                    else player().setAudioTrack(tracks[i - 2].id);
                });
    }

    private void equalizer() {
        String[] presets = new String[MediaPlayer.Equalizer.getPresetCount() + 1];
        presets[0] = "Отключить";
        for (int i = 1; i < presets.length; i++)
            presets[i] = MediaPlayer.Equalizer.getPresetName(i - 1);
        choose(
                "Эквалайзер",
                presets,
                i ->
                        player().setEqualizer(
                                        i == 0
                                                ? null
                                                : MediaPlayer.Equalizer.createFromPreset(i - 1)));
    }

    private void delay(boolean subtitle) {
        long current = (subtitle ? player().getSpuDelay() : player().getAudioDelay()) / 1000;
        int[] steps = {-500, -100, -50, 0, 50, 100, 500};
        choose(
                "Сдвиг  ·  " + current + " мс",
                new String[] {
                    "−500 мс", "−100 мс", "−50 мс", "Сбросить", "+50 мс", "+100 мс", "+500 мс"
                },
                i -> {
                    long target = steps[i] == 0 ? 0 : current + steps[i];
                    if (subtitle) player().setSpuDelay(target * 1000);
                    else player().setAudioDelay(target * 1000);
                    screen.message(target + " мс");
                });
    }

    void importSubtitle(Uri uri) {
        worker.execute(
                () -> {
                    try {
                        String name = new Documents(screen.getContentResolver()).title(uri);
                        File file =
                                File.createTempFile(
                                        "captions-", Controls.suffix(name), screen.getCacheDir());
                        try (InputStream in = screen.getContentResolver().openInputStream(uri);
                                OutputStream out = new FileOutputStream(file)) {
                            if (in == null) throw new IOException();
                            Controls.copySubtitle(in, out);
                        }
                        screen.runOnUiThread(
                                () -> {
                                    if (!screen.isDestroyed()
                                            && screen.ready()
                                            && session().current().equals(subtitleFor)) {
                                        boolean ok =
                                                player().addSlave(
                                                                IMedia.Slave.Type.Subtitle,
                                                                Uri.fromFile(file),
                                                                true);
                                        screen.toast(
                                                ok
                                                        ? "Субтитры добавлены"
                                                        : "Не удалось подключить субтитры");
                                    }
                                });
                    } catch (IOException | RuntimeException bad) {
                        screen.runOnUiThread(
                                () -> screen.toast("Не удалось открыть субтитры. Максимум 8 МБ."));
                    }
                });
    }

    void more() {
        Playback p = policy();
        long left = p.remaining(SystemClock.elapsedRealtime());
        String loop =
                p.a() < 0 ? "Задать начало A" : p.b() < 0 ? "Задать конец B" : "Снять повтор A–B";
        String[] repeats = {"выкл.", "одно видео", "вся очередь"};
        choose(
                "Воспроизведение",
                new String[] {
                    "Закладки",
                    "Главы",
                    loop,
                    "Повтор  ·  " + repeats[p.repeat.ordinal()],
                    "Перемешать очередь",
                    "Таймер сна" + (left > 0 ? "  ·  " + Playback.time(left) : ""),
                    "Фоновый звук  ·  " + (service().background ? "вкл." : "выкл."),
                    "Декодер  ·  " + (service().engine.hardware ? "авто" : "программный"),
                    "Управление жестами"
                },
                i -> {
                    switch (i) {
                        case 0 -> bookmarks();
                        case 1 -> chapters();
                        case 2 -> {
                            p.loopPoint(Math.max(0, service().engine.position()));
                            screen.message(
                                    p.a() < 0
                                            ? "Повтор снят"
                                            : "A  "
                                                    + Playback.time(p.a())
                                                    + (p.b() < 0
                                                            ? "  ·  выберите B"
                                                            : "   B  " + Playback.time(p.b())));
                        }
                        case 3 ->
                                choose(
                                        "Повтор",
                                        repeats,
                                        j -> p.repeat = Playback.Repeat.values()[j]);
                        case 4 -> {
                            p.shuffle(new Random());
                            queue();
                        }
                        case 5 -> timer();
                        case 6 -> {
                            service().background = !service().background;
                            screen.message(
                                    service().background
                                            ? "Фоновый звук включён"
                                            : "Фоновый звук выключен");
                        }
                        case 7 -> {
                            service().engine.hardware = !service().engine.hardware;
                            session().select(session().current());
                        }
                        case 8 ->
                                new AlertDialog.Builder(screen)
                                        .setTitle("Жесты")
                                        .setMessage(
                                                "Двойное касание по краям — ±10 секунд, по центру —"
                                                    + " пауза.\n\n"
                                                    + "Проведите по горизонтали для перемотки. По"
                                                    + " вертикали слева меняется яркость, справа —"
                                                    + " громкость.")
                                        .setPositiveButton("Понятно", null)
                                        .show();
                    }
                });
    }

    private void timer() {
        int[] minutes = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120};
        String[] options = new String[minutes.length];
        options[0] = "Отключить";
        for (int i = 1; i < options.length; i++) options[i] = minutes[i] + " мин";
        choose(
                "Таймер сна",
                options,
                i -> {
                    policy().timer(SystemClock.elapsedRealtime(), minutes[i]);
                    screen.message(i == 0 ? "Таймер отключён" : options[i]);
                });
    }

    private void bookmarks() {
        Video video = service().current();
        if (video == null) return;
        List<Long> marks = video.marks();
        String[] rows = new String[marks.size() + 1];
        rows[0] = "＋  Добавить закладку";
        for (int i = 0; i < marks.size(); i++) rows[i + 1] = Playback.time(marks.get(i));
        choose(
                "Закладки",
                rows,
                i -> {
                    if (!video.uri().equals(session().current())) return;
                    if (i == 0) {
                        long time = Math.max(0, service().engine.position());
                        if (!marks.contains(time)) screen.app().library.mark(video.uri(), time);
                        screen.message("Закладка  ·  " + Playback.time(time));
                    } else {
                        long time = marks.get(i - 1);
                        choose(
                                Playback.time(time),
                                new String[] {"Перейти", "Удалить закладку"},
                                j -> {
                                    if (j == 0) session().seek(time);
                                    else screen.app().library.mark(video.uri(), time);
                                });
                    }
                });
    }

    private void chapters() {
        MediaPlayer.Chapter[] chapters = player().getChapters(-1);
        if (chapters == null || chapters.length == 0) {
            screen.toast("В видео нет глав");
            return;
        }
        String[] names = new String[chapters.length];
        for (int i = 0; i < names.length; i++)
            names[i] =
                    Playback.time(chapters[i].timeOffset)
                            + "  "
                            + (chapters[i].name == null ? "Глава " + (i + 1) : chapters[i].name);
        choose("Главы", names, i -> player().setChapter(i));
    }
}
