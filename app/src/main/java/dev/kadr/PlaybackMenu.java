package dev.kadr;

import android.app.AlertDialog;
import android.os.SystemClock;

import java.util.*;

/** What is played, how often, how fast and for how long. */
final class PlaybackMenu extends PlayerMenu {
    private final CaptureMenu capture;

    PlaybackMenu(PlayerActivity screen, CaptureMenu capture) {
        super(screen);
        this.capture = capture;
    }

    private Playback policy() {
        return session().policy();
    }

    void queue() {
        QueueDialog.show(screen, policy(), session()::select)
                .setOnDismissListener(dialog -> screen.hideLater());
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

    void show() {
        Playback p = policy();
        long left = p.remaining(SystemClock.elapsedRealtime());
        List<Row> rows = new ArrayList<>();
        // What is private is neither remembered nor copied out of its area.
        boolean open = !service().secret();
        if (open) rows.add(row(R.string.bookmarks, this::bookmarks));
        rows.add(row(R.string.chapters, this::chapters));
        if (open && engine().duration() > 0) rows.add(row(R.string.marks, new MarksMenu(screen)::show));
        rows.add(row(loopLabel(p), this::loop));
        if (open && capture.canClip()) rows.add(row(R.string.clip_save, capture::clip));
        rows.add(
                new Row(
                        text(R.string.repeat_mode, repeats()[p.repeat.ordinal()]),
                        () ->
                                choose(
                                        text(R.string.repeat),
                                        repeats(),
                                        i -> p.repeat = Playback.Repeat.values()[i])));
        rows.add(
                row(
                        R.string.queue_shuffle,
                        () -> {
                            p.shuffle(new Random());
                            queue();
                        }));
        rows.add(
                new Row(
                        left > 0
                                ? text(R.string.sleep_timer_left, Playback.time(left))
                                : text(R.string.sleep_timer),
                        this::timer));
        rows.add(
                row(
                        service().background()
                                ? R.string.background_menu_on
                                : R.string.background_menu_off,
                        this::background));
        rows.add(
                new Row(
                        labeled(
                                R.string.decoder,
                                Texts.decoder(screen, service().preferences.decoder())),
                        this::decoder));
        if (open) rows.add(row(R.string.screenshot, capture::screenshot));
        rows.add(row(R.string.info, new InfoMenu(screen)::show));
        rows.add(
                row(
                        screen.statistics.wanted() ? R.string.stats_hide : R.string.stats_show,
                        screen.statistics::toggle));
        rows.add(row(R.string.kids_mode, new KidsMenu(screen)::show));
        rows.add(row(R.string.gestures_menu, this::gestures));
        rows.add(row(R.string.keys_help, () -> KeyDialogs.help(screen)));
        choose(text(R.string.playback), rows);
    }

    private String[] repeats() {
        return new String[] {
            text(R.string.repeat_off), text(R.string.repeat_one), text(R.string.repeat_all)
        };
    }

    private void background() {
        settings().set(Preferences.BACKGROUND, !service().background());
        screen.message(
                text(
                        service().background()
                                ? R.string.background_on
                                : R.string.background_off));
    }

    void decoder() {
        List<Row> rows = new ArrayList<>();
        for (Decoder decoder : Decoder.values())
            rows.add(
                    new Row(
                            (decoder == service().preferences.decoder() ? "✓  " : "")
                                    + Texts.decoder(screen, decoder),
                            () -> {
                                service().preferences.chooseDecoder(decoder);
                                service().reload();
                            }));
        choose(text(R.string.decoder), rows);
    }

    private void gestures() {
        String skip = Texts.shortSeconds(screen, settings().get(Preferences.SKIP));
        new AlertDialog.Builder(screen)
                .setTitle(R.string.gestures)
                .setMessage(
                        text(R.string.gestures_help, skip)
                                + "\n\n"
                                + text(R.string.gestures_help_more))
                .setPositiveButton(R.string.got_it, null)
                .show();
    }

    private static int loopLabel(Playback p) {
        if (p.a() < 0) return R.string.loop_set_a;
        return p.b() < 0 ? R.string.loop_set_b : R.string.loop_clear;
    }

    private void loop() {
        Playback p = policy();
        p.loopPoint(Math.max(0, engine().position()));
        String a = Playback.time(p.a()), b = Playback.time(p.b());
        screen.message(
                p.a() < 0
                        ? text(R.string.loop_cleared)
                        : p.b() < 0
                                ? text(R.string.loop_from, a)
                                : text(R.string.loop_range, a, b));
    }

    void timer() {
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
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("＋  " + text(R.string.bookmark_add), () -> addBookmark(video)));
        for (long time : video.marks())
            rows.add(new Row(Playback.time(time), () -> bookmark(video, time)));
        choose(text(R.string.bookmarks), rows);
    }

    private void addBookmark(Video video) {
        if (!video.uri().equals(session().current())) return;
        long time = Math.max(0, engine().position());
        if (!video.marks().contains(time)) screen.app().library.mark(video.uri(), time);
        screen.message(text(R.string.bookmark_added, Playback.time(time)));
    }

    private void bookmark(Video video, long time) {
        if (!video.uri().equals(session().current())) return;
        choose(
                Playback.time(time),
                List.of(
                        row(R.string.bookmark_open, () -> session().seek(time)),
                        row(
                                R.string.bookmark_delete,
                                () -> screen.app().library.mark(video.uri(), time))));
    }

    private void chapters() {
        List<Chapter> chapters = engine().chapters();
        if (chapters.isEmpty()) {
            screen.toast(R.string.chapters_empty);
            return;
        }
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < chapters.size(); i++) {
            int index = i;
            rows.add(
                    new Row(
                            Playback.time(chapters.get(i).start())
                                    + "  "
                                    + Texts.chapter(screen, chapters.get(i), i),
                            () -> engine().chapter(index)));
        }
        choose(text(R.string.chapters), rows);
    }
}
