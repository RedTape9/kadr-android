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
        choose(text(R.string.playback), rows());
    }

    /** A film or programme of a TV source, whose own rows come first. */
    void show(String title, List<String> labels, List<Runnable> actions) {
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) rows.add(new Row(labels.get(i), actions.get(i)));
        rows.addAll(rows());
        choose(title, rows);
    }

    private boolean tv() {
        return service().live.active();
    }

    private List<Row> rows() {
        Playback p = policy();
        long left = p.remaining(SystemClock.elapsedRealtime());
        List<Row> rows = new ArrayList<>();
        // What is private is neither remembered nor copied out of its area.
        boolean open = !service().secret();
        if (open) rows.add(row(R.string.bookmarks, this::bookmarks));
        rows.add(row(R.string.chapters, this::chapters));
        if (open && engine().duration() > 0) rows.add(row(R.string.marks, new MarksMenu(screen)::show));
        rows.add(row(loopLabel(p), this::loop));
        if (open && !tv() && capture.canClip()) rows.add(row(R.string.clip_save, capture::clip));
        rows.add(
                new Row(
                        text(R.string.repeat_mode, repeats()[p.repeat.ordinal()]),
                        () ->
                                choose(
                                        text(R.string.repeat),
                                        repeats(),
                                        i -> p.repeat = Playback.Repeat.values()[i])));
        if (!tv()) rows.add(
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
        return rows;
    }

    /** What follows a film of a TV source is not in the queue. */
    private String[] repeats() {
        String off = text(R.string.repeat_off), one = text(R.string.repeat_one);
        return tv()
                ? new String[] {off, one}
                : new String[] {off, one, text(R.string.repeat_all)};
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
                            () -> service().choose(decoder)));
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
        String name = current();
        if (name == null) return;
        List<Row> rows = new ArrayList<>();
        rows.add(new Row("＋  " + text(R.string.bookmark_add), () -> addBookmark(name)));
        for (long time : marks())
            rows.add(new Row(Playback.time(time), () -> bookmark(name, time)));
        choose(text(R.string.bookmarks), rows);
    }

    /** Under which name bookmarks are kept, or null if they cannot be. */
    private String current() {
        if (tv()) return service().live.request().name();
        Video video = service().current();
        return video == null ? null : video.uri();
    }

    private List<Long> marks() {
        return tv() ? films().of(current()) : service().current().marks();
    }

    private FilmMarks films() {
        return new FilmMarks(screen);
    }

    private void flip(String name, long time) {
        if (tv()) films().flip(name, time);
        else screen.app().library.mark(name, time);
    }

    private void addBookmark(String name) {
        if (!name.equals(current())) return;
        long time = Math.max(0, engine().position());
        if (!marks().contains(time)) flip(name, time);
        screen.message(text(R.string.bookmark_added, Playback.time(time)));
    }

    private void bookmark(String name, long time) {
        if (!name.equals(current())) return;
        choose(
                Playback.time(time),
                List.of(
                        row(R.string.bookmark_open, () -> session().seek(time)),
                        row(
                                R.string.bookmark_delete,
                                () -> {
                                    if (name.equals(current())) flip(name, time);
                                })));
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
