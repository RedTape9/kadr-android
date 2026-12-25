package dev.kadr;

import android.app.AlertDialog;
import android.widget.CheckBox;
import android.widget.Spinner;

import dev.kadr.iptv.Programme;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Records programmes and series from the guide, and what is on in the player. */
final class RecordingActions {
    private static final long MINUTE = 60_000;

    /** Minutes to choose from where the guide does not tell when something ends. */
    private static final int[] LENGTHS = {15, 30, 60, 90, 120, 180, 240, 360};

    private RecordingActions() {}

    static void add(
            ProgrammeActions.Host host,
            ProgrammeActions.Situation situation,
            Consumer<ProgrammeActions.Action> to) {
        Screen screen = host.screen();
        Appointment planned = situation.recording();
        if (planned != null)
            to.accept(
                    new ProgrammeActions.Action(
                            screen.getString(R.string.record_cancel),
                            () -> screen.app().recordings.cancel(planned, host::changed)));
        else if (!situation.broadcast().over(System.currentTimeMillis()))
            to.accept(
                    new ProgrammeActions.Action(
                            screen.getString(R.string.record),
                            () -> ask(screen, situation.broadcast(), host::changed)));
    }

    private static void ask(Screen screen, Broadcast broadcast, Runnable changed) {
        Settings settings = screen.app().settings;
        Form form = new Form(screen, broadcast.programme().title());
        String[] scopes = {
            screen.getString(R.string.record_once),
            screen.getString(R.string.record_series),
            screen.getString(R.string.record_series_any)
        };
        Spinner scope = form.choice(R.string.record_scope, scopes, 0);
        Margins margins = new Margins(form, settings);
        CheckBox repeats = form.check(R.string.record_repeats, false);
        form.show(
                R.string.record,
                () -> {
                    margins.save();
                    RemindersActivity.ask(screen);
                    Recordings recordings = screen.app().recordings;
                    int chosen = scope.getSelectedItemPosition();
                    if (chosen == 0)
                        plan(
                                screen,
                                recordings.plan(broadcast, margins.before(), margins.after()),
                                changed);
                    else
                        recordings.series(
                                broadcast,
                                chosen == 2,
                                repeats.isChecked(),
                                margins.before(),
                                margins.after(),
                                () -> {
                                    screen.toast(R.string.record_series_added);
                                    changed.run();
                                });
                    return true;
                });
    }

    /** How much to record around a programme. */
    static final class Margins {
        private final Settings settings;
        private final Spinner before, after;

        Margins(Form form, Settings settings) {
            this.settings = settings;
            before = choice(form, R.string.replay_before, IptvPreferences.RECORD_BEFORE);
            after = choice(form, R.string.replay_after, IptvPreferences.RECORD_AFTER);
        }

        private Spinner choice(Form form, int label, Setting.Choice<Integer> setting) {
            List<Integer> options = setting.options();
            String[] labels = new String[options.size()];
            for (int i = 0; i < labels.length; i++)
                labels[i] = GuideTexts.minutes(form.screen(), options.get(i));
            return form.choice(label, labels, options.indexOf(settings.get(setting)));
        }

        int before() {
            return IptvPreferences.RECORD_BEFORE.options().get(before.getSelectedItemPosition());
        }

        int after() {
            return IptvPreferences.RECORD_AFTER.options().get(after.getSelectedItemPosition());
        }

        /** What was chosen last is likely to be wanted next time. */
        void save() {
            settings.set(IptvPreferences.RECORD_BEFORE, before());
            settings.set(IptvPreferences.RECORD_AFTER, after());
        }
    }

    /** Tells about other recordings that need the same connection before anything is planned. */
    static void plan(Screen screen, Appointment wanted, Runnable changed) {
        Recordings recordings = screen.app().recordings;
        Runnable add =
                () ->
                        recordings.add(
                                wanted,
                                () -> {
                                    screen.toast(
                                            screen.getString(
                                                    R.string.record_planned,
                                                    Texts.clock(screen, wanted.due())));
                                    changed.run();
                                });
        checked(screen, wanted, add);
    }

    private static void checked(Screen screen, Appointment wanted, Runnable action) {
        screen.app()
                .recordings
                .check(
                        wanted,
                        check -> {
                            if (screen.isDestroyed()) return;
                            String text = warning(screen, check);
                            if (text.isEmpty()) action.run();
                            else
                                new AlertDialog.Builder(screen)
                                        .setTitle(R.string.record_conflict)
                                        .setMessage(text)
                                        .setNegativeButton(R.string.cancel, null)
                                        .setPositiveButton(
                                                R.string.record_anyway,
                                                (dialog, button) -> action.run())
                                        .show();
                        });
    }

    private static String warning(Screen screen, Recordings.Check check) {
        if (!check.conflicts().isEmpty())
            return screen.getString(
                    R.string.record_conflict_with, String.join(", ", check.conflicts()));
        return check.exclusive() ? screen.getString(R.string.record_exclusive) : "";
    }

    /** Rows for the menu of the player. */
    static void menu(PlayerActivity screen, LiveTv live, BiConsumer<String, Runnable> row) {
        Recordings recordings = screen.app().recordings;
        Recording running = recordings.of(live.request().entry());
        MediaEngine engine = screen.service.engine;
        if (running != null)
            row.accept(
                    screen.getString(R.string.record_stop), () -> recordings.stop(running.id()));
        else if (engine.recording())
            row.accept(screen.getString(R.string.record_stop), engine::stopRecording);
        else if (live.fetchable())
            row.accept(screen.getString(R.string.record_now), () -> now(screen, live));
        else if (live.playable())
            row.accept(
                    screen.getString(R.string.record_now),
                    () -> {
                        String folder = RecordingFiles.folder(screen).getPath();
                        screen.toast(
                                live.record(folder)
                                        ? R.string.record_player
                                        : R.string.save_failed);
                    });
    }

    private static void now(PlayerActivity screen, LiveTv live) {
        long now = System.currentTimeMillis();
        IptvEntry channel = live.request().entry();
        List<Programme> programmes = live.programmes();
        Programme on =
                !programmes.isEmpty() && programmes.get(0).start() <= now
                        ? programmes.get(0)
                        : null;
        int first = on == null ? 0 : 1;
        String[] labels = new String[LENGTHS.length + first];
        if (on != null)
            labels[0] =
                    screen.getString(
                            R.string.record_to_end, on.title(), Texts.clock(screen, on.stop()));
        for (int i = 0; i < LENGTHS.length; i++)
            labels[first + i] = GuideTexts.minutes(screen, LENGTHS[i]);
        new AlertDialog.Builder(screen)
                .setTitle(R.string.record_now)
                .setItems(
                        labels,
                        (dialog, index) -> {
                            long stop =
                                    index < first
                                            ? on.stop()
                                                    + screen.app()
                                                                    .settings
                                                                    .get(
                                                                            IptvPreferences
                                                                                    .RECORD_AFTER)
                                                            * MINUTE
                                            : now + LENGTHS[index - first] * MINUTE;
                            start(screen, channel, during(channel, on, now, stop));
                        })
                .show();
    }

    private static Programme during(IptvEntry channel, Programme on, long now, long stop) {
        if (on == null)
            return new Programme("", now, stop, channel.name(), "", "", "", "", "");
        return new Programme(
                on.channel(),
                on.start(),
                stop,
                on.title(),
                on.subtitle(),
                on.description(),
                on.category(),
                on.logo(),
                on.episode(),
                on.rating());
    }

    private static void start(Screen screen, IptvEntry channel, Programme programme) {
        RemindersActivity.ask(screen);
        Recordings recordings = screen.app().recordings;
        Broadcast broadcast = new Broadcast(channel, programme);
        Runnable start =
                () ->
                        recordings.now(
                                broadcast,
                                () ->
                                        screen.toast(
                                                screen.getString(
                                                        R.string.record_until_time,
                                                        Texts.clock(screen, programme.stop()))));
        checked(screen, recordings.plan(broadcast, 0, 0), start);
    }
}
