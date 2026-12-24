package dev.kadr;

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

    private String text(int id, Object... values) {
        return screen.getString(id, values);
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
                            + Texts.title(screen, entry);
        }
        choose(text(R.string.queue_size, names.length), names, i -> session().select(uris.get(i)));
    }

    void speed() {
        List<Float> rates = Preferences.SPEED.options();
        choose(
                text(R.string.speed),
                rates.stream().map(rate -> Texts.speed(screen, rate)).toArray(String[]::new),
                i -> {
                    service().preferences.chooseSpeed(rates.get(i));
                    service().changed();
                });
    }

    void scale() {
        VideoScale[] values = VideoScale.values();
        choose(
                text(R.string.scale),
                Arrays.stream(values).map(v -> Texts.scale(screen, v)).toArray(String[]::new),
                i -> service().preferences.chooseScale(values[i]));
    }

    void tracks(boolean subtitle) {
        MediaPlayer.TrackDescription[] tracks =
                subtitle ? player().getSpuTracks() : player().getAudioTracks();
        int n = tracks == null ? 0 : tracks.length;
        String[] labels = new String[n + 2];
        labels[0] = text(subtitle ? R.string.subtitles_open : R.string.equalizer);
        labels[1] = text(subtitle ? R.string.subtitles_delay : R.string.audio_delay);
        int current = subtitle ? player().getSpuTrack() : player().getAudioTrack();
        for (int j = 0; j < n; j++) {
            var track = tracks[j];
            labels[j + 2] =
                    (current == track.id ? "✓  " : "")
                            + (track.id == -1 ? text(R.string.turn_off) : track.name);
        }
        choose(
                text(subtitle ? R.string.subtitles : R.string.audio),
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
                    else {
                        String id = Integer.toString(tracks[i - 2].id);
                        if (subtitle) service().preferences.chooseSubtitleTrack(id);
                        else service().preferences.chooseAudioTrack(id);
                    }
                });
    }

    private void equalizer() {
        String[] presets = new String[MediaPlayer.Equalizer.getPresetCount() + 1];
        presets[0] = text(R.string.turn_off);
        for (int i = 1; i < presets.length; i++)
            presets[i] = MediaPlayer.Equalizer.getPresetName(i - 1);
        choose(
                text(R.string.equalizer),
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
        String[] labels = new String[steps.length];
        for (int i = 0; i < steps.length; i++)
            labels[i] =
                    steps[i] == 0
                            ? text(R.string.delay_reset)
                            : Texts.milliseconds(screen, steps[i]);
        choose(
                text(R.string.delay, Texts.milliseconds(screen, current)),
                labels,
                i -> {
                    long target = steps[i] == 0 ? 0 : current + steps[i];
                    if (subtitle) service().preferences.chooseSubtitleDelay(target);
                    else service().preferences.chooseAudioDelay(target);
                    screen.message(Texts.milliseconds(screen, target));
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
                                                        ? R.string.subtitles_added
                                                        : R.string.subtitles_failed);
                                    }
                                });
                    } catch (IOException | RuntimeException bad) {
                        screen.runOnUiThread(
                                () -> screen.toast(R.string.subtitles_unreadable));
                    }
                });
    }

    void more() {
        Playback p = policy();
        long left = p.remaining(SystemClock.elapsedRealtime());
        String loop =
                text(
                        p.a() < 0
                                ? R.string.loop_set_a
                                : p.b() < 0 ? R.string.loop_set_b : R.string.loop_clear);
        String[] repeats = {
            text(R.string.repeat_off), text(R.string.repeat_one), text(R.string.repeat_all)
        };
        choose(
                text(R.string.playback),
                new String[] {
                    text(R.string.bookmarks),
                    text(R.string.chapters),
                    loop,
                    text(R.string.repeat_mode, repeats[p.repeat.ordinal()]),
                    text(R.string.queue_shuffle),
                    left > 0
                            ? text(R.string.sleep_timer_left, Playback.time(left))
                            : text(R.string.sleep_timer),
                    text(
                            service().background()
                                    ? R.string.background_menu_on
                                    : R.string.background_menu_off),
                    text(
                            service().preferences.hardware()
                                    ? R.string.decoder_auto
                                    : R.string.decoder_software),
                    text(R.string.gestures_menu)
                },
                i -> {
                    switch (i) {
                        case 0 -> bookmarks();
                        case 1 -> chapters();
                        case 2 -> {
                            p.loopPoint(Math.max(0, service().engine.position()));
                            screen.message(loopMessage(p));
                        }
                        case 3 ->
                                choose(
                                        text(R.string.repeat),
                                        repeats,
                                        j -> p.repeat = Playback.Repeat.values()[j]);
                        case 4 -> {
                            p.shuffle(new Random());
                            queue();
                        }
                        case 5 -> timer();
                        case 6 -> {
                            screen.app().settings.set(Preferences.BACKGROUND, !service().background());
                            screen.message(
                                    text(
                                            service().background()
                                                    ? R.string.background_on
                                                    : R.string.background_off));
                        }
                        case 7 -> {
                            service().preferences.chooseHardware(!service().preferences.hardware());
                            session().select(session().current());
                        }
                        case 8 ->
                                new AlertDialog.Builder(screen)
                                        .setTitle(R.string.gestures)
                                        .setMessage(
                                                text(
                                                        R.string.gestures_help,
                                                        Texts.shortSeconds(
                                                                screen,
                                                                screen.app()
                                                                        .settings
                                                                        .get(Preferences.SKIP))))
                                        .setPositiveButton(R.string.got_it, null)
                                        .show();
                    }
                });
    }

    private String loopMessage(Playback p) {
        if (p.a() < 0) return text(R.string.loop_cleared);
        if (p.b() < 0) return text(R.string.loop_from, Playback.time(p.a()));
        return text(R.string.loop_range, Playback.time(p.a()), Playback.time(p.b()));
    }

    private void timer() {
        int[] minutes = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120};
        String[] options = new String[minutes.length];
        options[0] = text(R.string.turn_off);
        for (int i = 1; i < options.length; i++) options[i] = text(R.string.minutes, minutes[i]);
        choose(
                text(R.string.sleep_timer),
                options,
                i -> {
                    policy().timer(SystemClock.elapsedRealtime(), minutes[i]);
                    screen.message(i == 0 ? text(R.string.sleep_timer_off) : options[i]);
                });
    }

    private void bookmarks() {
        Video video = service().current();
        if (video == null) return;
        List<Long> marks = video.marks();
        String[] rows = new String[marks.size() + 1];
        rows[0] = "＋  " + text(R.string.bookmark_add);
        for (int i = 0; i < marks.size(); i++) rows[i + 1] = Playback.time(marks.get(i));
        choose(
                text(R.string.bookmarks),
                rows,
                i -> {
                    if (!video.uri().equals(session().current())) return;
                    if (i == 0) {
                        long time = Math.max(0, service().engine.position());
                        if (!marks.contains(time)) screen.app().library.mark(video.uri(), time);
                        screen.message(text(R.string.bookmark_added, Playback.time(time)));
                    } else {
                        long time = marks.get(i - 1);
                        choose(
                                Playback.time(time),
                                new String[] {
                                    text(R.string.bookmark_open), text(R.string.bookmark_delete)
                                },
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
            screen.toast(R.string.chapters_empty);
            return;
        }
        String[] names = new String[chapters.length];
        for (int i = 0; i < names.length; i++)
            names[i] =
                    Playback.time(chapters[i].timeOffset)
                            + "  "
                            + (chapters[i].name == null
                                    ? text(R.string.chapter_number, i + 1)
                                    : chapters[i].name);
        choose(text(R.string.chapters), names, i -> player().setChapter(i));
    }
}
