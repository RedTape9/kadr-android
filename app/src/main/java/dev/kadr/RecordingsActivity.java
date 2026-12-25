package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.IptvException;

import java.util.*;

/** Running, planned and finished recordings. */
public final class RecordingsActivity extends Screen {
    private static final long SECOND = 1000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Long, Rows.Row> running = new HashMap<>();
    private Recordings recordings;
    private Rows rows;
    private StateView state;
    private int generation;

    static PendingIntent tap(Context context) {
        return PendingIntent.getActivity(
                context,
                0,
                new Intent(context, RecordingsActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE);
    }

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        recordings = app().recordings;
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        pad(header, 6, 4);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.record_title), 20);
        single(title);
        pad(title, 6, 0);
        flex(header, title);
        root.addView(header, MATCH_PARENT, dp(56));
        rows = new Rows(this);
        FrameLayout body = new FrameLayout(this);
        body.addView(rows.view, MATCH_PARENT, MATCH_PARENT);
        state = new StateView(this);
        body.addView(state, MATCH_PARENT, MATCH_PARENT);
        state.loading();
        flex(root, body);
        setContentView(root);
    }

    protected void onStart() {
        super.onStart();
        // Android may have kept the app from doing so by itself.
        recordings.resume();
        app().planner.check(this::reload);
        handler.postDelayed(tick, SECOND);
    }

    protected void onStop() {
        handler.removeCallbacksAndMessages(null);
        super.onStop();
    }

    private final Runnable tick =
            new Runnable() {
                public void run() {
                    boolean over = false;
                    for (long each : running.keySet()) over |= !recordings.wanted(each);
                    if (over) reload();
                    else running.forEach((id, row) -> row.more().setText(progress(id)));
                    handler.postDelayed(this, SECOND);
                }
            };

    /**
     * @param sizes of the finished recordings in bytes
     */
    private record Overview(
            List<Recording> recordings,
            Map<Long, Long> sizes,
            List<Recording.Rule> rules,
            Set<Long> conflicts) {}

    private void reload() {
        int current = ++generation;
        app().planner.list(
                Recordings.PURPOSE,
                planned ->
                        app()
                                .iptv
                                .recordings(
                                        store -> overview(store, planned),
                                        new Overview(List.of(), Map.of(), List.of(), Set.of()),
                                        found -> {
                                            if (current != generation || isDestroyed()) return;
                                            show(planned, found);
                                        }));
    }

    private Overview overview(RecordingStore store, List<Appointment> planned) {
        RecordingFiles files = new RecordingFiles(this);
        Map<Long, Long> sizes = new HashMap<>();
        List<Recording> all = store.list();
        for (Recording each : all) {
            long size = 0;
            for (String part : each.parts()) size += files.size(part);
            sizes.put(each.id(), size);
        }
        Set<Long> conflicts = new HashSet<>();
        for (Appointment each : planned)
            if (!store.conflicts(each).isEmpty()) conflicts.add(each.id());
        return new Overview(all, sizes, store.rules(), conflicts);
    }

    private void show(List<Appointment> planned, Overview all) {
        rows.clear();
        running.clear();
        if (planned.isEmpty() && all.recordings().isEmpty() && all.rules().isEmpty()) {
            state.show(
                    R.drawable.ic_record,
                    R.string.state_no_recordings,
                    R.string.record_none,
                    R.string.record_manual,
                    this::manual);
            return;
        }
        state.hide();
        long now = System.currentTimeMillis();
        List<Recording> finished = new ArrayList<>();
        List<Recording> active = new ArrayList<>();
        for (Recording each : all.recordings())
            (each.state() == Recording.State.RUNNING ? active : finished).add(each);
        if (!planned.isEmpty() || !active.isEmpty()) permissions();
        if (!active.isEmpty()) rows.heading(R.string.record_running);
        for (Recording each : active) {
            Rows.Row row = rows.row(name(each), progress(each.id()), null);
            row.view()
                    .addView(
                            icon(
                                    R.drawable.ic_close,
                                    R.string.record_stop,
                                    () -> recordings.stop(each.id())));
            running.put(each.id(), row);
        }
        rows.heading(R.string.record_planned_title);
        if (planned.isEmpty()) rows.note(R.string.record_none, null);
        for (Appointment each : planned) {
            String when =
                    when(each.start(), each.stop(), now)
                            + "  ·  "
                            + each.channel()
                            + (all.conflicts().contains(each.id())
                                    ? "\n" + getString(R.string.record_conflict)
                                    : "");
            Rows.Row row = rows.row(each.title(), when, null);
            row.view()
                    .addView(
                            icon(
                                    R.drawable.ic_delete,
                                    R.string.record_cancel,
                                    () -> recordings.cancel(each, this::reload)));
        }
        rows.button(R.string.record_manual, this::manual);
        if (!all.rules().isEmpty()) rows.heading(R.string.record_series_title);
        for (Recording.Rule each : all.rules()) {
            Rows.Row row =
                    rows.row(
                            each.title(),
                            each.key().isEmpty()
                                    ? getString(R.string.record_any_channel)
                                    : each.channel(),
                            null);
            row.view()
                    .addView(
                            icon(
                                    R.drawable.ic_delete,
                                    R.string.record_series_remove,
                                    () -> recordings.removeSeries(each, this::reload)));
        }
        rows.heading(R.string.record_finished);
        if (finished.isEmpty()) rows.note(R.string.record_finished_none, null);
        for (Recording each : finished) {
            Rows.Row row =
                    rows.row(
                            each.title(),
                            facts(each, all.sizes().get(each.id()), now),
                            each.parts().isEmpty() ? null : () -> play(each));
            row.view().addView(icon(R.drawable.ic_more, R.string.more, () -> menu(each)));
        }
    }

    private void manual() {
        new ManualRecording(this, this::reload).ask();
    }

    private static String name(Recording recording) {
        return recording.title().equals(recording.channel())
                ? recording.title()
                : recording.title() + "  ·  " + recording.channel();
    }

    private String when(long start, long stop, long now) {
        return GuideTexts.longDay(this, start, now)
                + "  ·  "
                + Texts.clock(this, start)
                + "–"
                + Texts.clock(this, stop);
    }

    private String progress(long recording) {
        Recordings.Progress progress = recordings.progress(recording);
        if (progress == null) return getString(R.string.record_starting);
        String size = Formatter.formatShortFileSize(this, progress.bytes());
        return progress.receiving()
                ? size
                : size + "  ·  " + getString(R.string.record_waiting);
    }

    private String facts(Recording recording, long size, long now) {
        StringBuilder text = new StringBuilder(when(recording.start(), recording.stop(), now));
        if (!recording.channel().isEmpty()) text.append("  ·  ").append(recording.channel());
        int parts = recording.parts().size();
        if (parts > 0) text.append("  ·  ").append(Formatter.formatShortFileSize(this, size));
        if (parts > 1)
            text.append("  ·  ")
                    .append(
                            getResources()
                                    .getQuantityString(R.plurals.record_parts, parts, parts));
        if (recording.failure() != null) text.append("\n").append(failure(recording));
        return text.toString();
    }

    private String failure(Recording recording) {
        // Used for those that never began.
        if (recording.failure().equals(IptvException.Reason.TIMEOUT.name())
                && recording.parts().isEmpty()) return getString(R.string.record_missed);
        return IptvTexts.reason(this, IptvException.Reason.valueOf(recording.failure()));
    }

    private void permissions() {
        if (!app().reminders.allowed())
            rows.note(
                    R.string.record_notifications,
                    () ->
                            startActivity(
                                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                            .putExtra(
                                                    Settings.EXTRA_APP_PACKAGE, getPackageName())));
        if (Build.VERSION.SDK_INT >= 31 && !new Alarms(this).exact())
            rows.note(
                    R.string.record_exact,
                    () ->
                            startActivity(
                                    new Intent(
                                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            Uri.fromParts("package", getPackageName(), null))));
        if (!getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()))
            rows.note(
                    R.string.record_battery,
                    () -> {
                        try {
                            startActivity(
                                    new Intent(
                                            Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                        } catch (ActivityNotFoundException none) {
                            toast(R.string.record_battery_none);
                        }
                    });
    }

    private void play(Recording recording) {
        addToLibrary(recording);
        play(recording.parts().get(0), recording.parts());
    }

    private void addToLibrary(Recording recording) {
        int count = recording.parts().size();
        for (int i = 0; i < count; i++) {
            String uri = recording.parts().get(i);
            if (app().library.get(uri) == null)
                app().library.add(uri, count == 1 ? name(recording) : name(recording) + " " + (i + 1));
        }
    }

    private void menu(Recording recording) {
        boolean playable = !recording.parts().isEmpty();
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (playable) {
            labels.add(getString(R.string.play));
            actions.add(() -> play(recording));
            labels.add(getString(R.string.record_to_library));
            actions.add(
                    () -> {
                        addToLibrary(recording);
                        toast(R.string.record_in_library);
                    });
        }
        if (!recording.plan().details().isEmpty()) {
            labels.add(getString(R.string.record_details));
            actions.add(
                    () ->
                            new AlertDialog.Builder(this)
                                    .setTitle(recording.title())
                                    .setMessage(recording.plan().details())
                                    .setPositiveButton(R.string.got_it, null)
                                    .show());
        }
        labels.add(getString(R.string.iptv_delete));
        actions.add(() -> confirmDelete(recording));
        new AlertDialog.Builder(this)
                .setTitle(recording.title())
                .setItems(labels.toArray(new String[0]), (dialog, i) -> actions.get(i).run())
                .show();
    }

    private void confirmDelete(Recording recording) {
        new AlertDialog.Builder(this)
                .setTitle(recording.title())
                .setMessage(R.string.record_delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.iptv_delete,
                        (dialog, button) -> recordings.delete(recording, this::reload))
                .show();
    }
}
