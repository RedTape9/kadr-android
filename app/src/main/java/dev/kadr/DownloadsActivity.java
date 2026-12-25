package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import java.util.*;

/** The download queue and where it saves its files. */
public final class DownloadsActivity extends Screen {
    private static final int FOLDER = 1, NOTIFICATIONS = 2;
    private final Runnable update = this::load;
    private Downloads downloads;
    private NetworkRows rows;
    private TextView folder;
    private boolean asked;

    /**
     * Puts a video into the queue.
     *
     * @param source see {@link Origins}
     */
    static void add(Screen screen, String source, String title) {
        Downloads downloads = screen.app().downloads;
        downloads.add(
                source,
                title,
                () -> {
                    if (screen.isDestroyed()) return;
                    screen.toast(R.string.download_added);
                    if (downloads.folder.chosen()) DownloadHost.start(screen);
                    else screen.startActivity(new Intent(screen, DownloadsActivity.class));
                });
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        downloads = app().downloads;
        rows = new NetworkRows(this);
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.downloads), 22);
        single(title);
        pad(title, 10, 0);
        flex(header, title);
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        root.addView(folderRow(), MATCH_PARENT, WRAP_CONTENT);
        FrameLayout body = new FrameLayout(this);
        ListView list = new ListView(this);
        list.setAdapter(rows);
        list.setDivider(null);
        list.setOnItemClickListener((parent, v, i, id) -> rows.getItem(i).open().run());
        list.setOnItemLongClickListener(
                (parent, v, i, id) -> {
                    rows.getItem(i).more().run();
                    return true;
                });
        body.addView(list);
        StateView empty = new StateView(this);
        empty.show(
                R.drawable.ic_download,
                R.string.state_no_downloads,
                R.string.download_empty,
                R.string.network,
                () -> Navigation.open(this, Destination.NETWORK));
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
        list.setEmptyView(empty);
        flex(root, body);
        setContentView(root);
    }

    private View folderRow() {
        LinearLayout row = box(true);
        pad(row, 18, 10);
        row.setMinimumHeight(dp(56));
        row.setFocusable(true);
        row.setBackground(tile(palette.background(), 12));
        row.setOnClickListener(v -> choose());
        TextView label = heading(getString(R.string.download_folder), 16);
        folder = text("", 14, palette.accent());
        for (TextView line : new TextView[] {label, folder}) {
            line.setGravity(Gravity.START);
            line.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            line.setPadding(0, dp(2), 0, dp(2));
            row.addView(line, MATCH_PARENT, WRAP_CONTENT);
        }
        return row;
    }

    protected void onStart() {
        super.onStart();
        downloads.watch(update);
        load();
        resume();
    }

    protected void onStop() {
        downloads.unwatch(update);
        super.onStop();
    }

    /** Goes on after the app was closed or a folder was chosen. */
    private void resume() {
        downloads.list(
                all -> {
                    if (isDestroyed() || app().lock.locked()) return;
                    if (all.stream().noneMatch(each -> each.state() == Download.State.WAITING)) return;
                    if (downloads.folder.chosen()) {
                        askForNotifications();
                        DownloadHost.start(this);
                    } else if (!asked) {
                        asked = true;
                        ask();
                    }
                });
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT < 33 || asked) return;
        asked = true;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(
                    new String[] {Manifest.permission.POST_NOTIFICATIONS}, NOTIFICATIONS);
    }

    private void ask() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.download_folder)
                .setMessage(R.string.download_folder_hint)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.download_folder_choose, (dialog, which) -> choose())
                .show();
    }

    private void choose() {
        try {
            startActivityForResult(DownloadFolder.request(), FOLDER);
        } catch (ActivityNotFoundException television) {
            toast(R.string.download_no_chooser);
        }
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != FOLDER || result != RESULT_OK || data == null || data.getData() == null) return;
        try {
            downloads.folder.choose(data.getData());
        } catch (SecurityException denied) {
            toast(R.string.network_error_storage);
        }
        load();
        resume();
    }

    private void load() {
        String name = DownloadFolder.name(downloads.folder.address());
        folder.setText(
                downloads.folder.chosen()
                        ? name.isEmpty() ? getString(R.string.download_folder_root) : name
                        : getString(R.string.download_folder_none));
        downloads.list(
                all -> {
                    if (isDestroyed()) return;
                    List<NetworkRow> shown = new ArrayList<>();
                    for (Download each : all)
                        if (!app().iptv.parental.hides(each.source())) shown.add(row(each));
                    rows.show(0, shown);
                });
    }

    private NetworkRow row(Download download) {
        Downloads.Progress progress = downloads.progress();
        boolean active = progress != null && progress.id() == download.id();
        long done = active ? progress.done() : download.done();
        long size = active ? progress.size() : download.size();
        boolean complete = download.state() == Download.State.DONE;
        String amount =
                size <= 0
                        ? NetworkTexts.size(this, done)
                        : complete
                                ? NetworkTexts.size(this, size)
                                : getString(
                                        R.string.download_amount,
                                        NetworkTexts.size(this, done),
                                        NetworkTexts.size(this, size));
        String state = state(download, active);
        return new NetworkRow(
                complete ? R.drawable.ic_play : R.drawable.ic_download,
                download.title(),
                done <= 0 && !complete ? state : amount + " · " + state,
                complete || size <= 0 ? -1 : (int) (100 * done / size),
                "",
                () -> tap(download),
                () -> menu(download));
    }

    private String state(Download download, boolean active) {
        if (active) return getString(R.string.download_running);
        return switch (download.state()) {
            case WAITING ->
                    getString(
                            downloads.working()
                                    ? R.string.download_queued
                                    : R.string.download_waiting);
            case PAUSED -> getString(R.string.download_paused);
            case DONE -> getString(R.string.download_done);
            case FAILED ->
                    getString(
                            download.reason() == null
                                    ? R.string.network_error_server
                                    : NetworkTexts.failure(
                                            new dev.kadr.sources.SourceException(download.reason())));
        };
    }

    private void tap(Download download) {
        switch (download.state()) {
            case WAITING -> downloads.state(download, Download.State.PAUSED, () -> {});
            case PAUSED, FAILED ->
                    downloads.state(download, Download.State.WAITING, this::resume);
            case DONE -> play(download);
        }
    }

    private void play(Download download) {
        app().library.add(download.file(), download.title());
        app().queue = Collections.singletonList(download.file());
        startActivity(
                new Intent(this, PlayerActivity.class).setData(Uri.parse(download.file())));
    }

    private void menu(Download download) {
        boolean complete = download.state() == Download.State.DONE;
        Map<Integer, Runnable> actions = new LinkedHashMap<>();
        actions.put(
                switch (download.state()) {
                    case WAITING -> R.string.pause;
                    case PAUSED, FAILED -> R.string.download_resume;
                    case DONE -> R.string.notification_play;
                },
                () -> tap(download));
        if (complete)
            actions.put(R.string.download_forget, () -> downloads.remove(download, false));
        actions.put(R.string.download_delete, () -> downloads.remove(download, true));
        List<Runnable> all = new ArrayList<>(actions.values());
        new AlertDialog.Builder(this)
                .setTitle(download.title())
                .setItems(
                        actions.keySet().stream().map(this::getString).toArray(String[]::new),
                        (dialog, i) -> all.get(i).run())
                .show();
    }
}
