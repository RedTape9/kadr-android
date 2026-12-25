package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;

import java.util.*;
import java.util.stream.Collectors;

/** The private videos. Shows nothing until it is unlocked and never appears in screenshots. */
public final class PrivateActivity extends Screen {
    private static final int FILES = 31, PERMISSION = 32;
    private LinearLayout rows;
    private StateView state;
    private View content;
    private PrivateImport imports;
    private boolean asking;

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        AppLock.secure(getWindow(), true);
        imports = new PrivateImport(this);
        LinearLayout root = box(true);
        safeArea(root);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        TextView title = heading(getString(R.string.private_area), 22);
        pad(title, 10, 0);
        single(title);
        flex(header, title);
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        LinearLayout page = box(true);
        ScrollView scroll = new Scroller(this);
        rows = box(true);
        rows.setGravity(Gravity.TOP);
        pad(rows, 8, 0);
        scroll.addView(rows);
        FrameLayout body = new FrameLayout(this);
        body.addView(scroll, MATCH_PARENT, MATCH_PARENT);
        state = new StateView(this);
        body.addView(state, MATCH_PARENT, MATCH_PARENT);
        flex(page, body);
        TextView add = heading(getString(R.string.private_add), 16);
        add.setTextColor(palette.onAccent());
        add.setMinHeight(dp(54));
        add.setBackground(tile(palette.accent(), 12));
        add.setFocusable(true);
        add.setOnClickListener(v -> add());
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        wide.setMargins(dp(16), dp(10), dp(16), dp(10));
        page.addView(add, wide);
        content = page;
        flex(root, page);
        content.setVisibility(View.INVISIBLE);
        setContentView(root);
    }

    protected void onResume() {
        super.onResume();
        if (app().lock.locked()) return;
        if (app().privacy.unlocked()) reveal();
        else ask();
    }

    protected void onStop() {
        super.onStop();
        content.setVisibility(View.INVISIBLE);
    }

    /** Leaving the area closes it. */
    protected void onDestroy() {
        if (isFinishing()) app().privacy.lock();
        super.onDestroy();
    }

    private void ask() {
        if (asking) return;
        asking = true;
        Runnable open =
                () -> {
                    asking = false;
                    app().privacy.unlock();
                    reveal();
                };
        if (app().pin.exists()) Unlock.ask(this, open);
        else new PinDialog(this).create(open);
        // A cancelled question can be asked again by touching the empty screen.
        content.getRootView().setOnClickListener(v -> retry());
    }

    private void retry() {
        asking = false;
        if (!app().privacy.unlocked()) ask();
    }

    private void reveal() {
        asking = false;
        content.getRootView().setOnClickListener(null);
        content.setVisibility(View.VISIBLE);
        refresh();
        imports.pending();
    }

    void refresh() {
        rows.removeAllViews();
        PrivateVideos videos = app().privacy.videos;
        if (!videos.ready()) {
            state.failed(
                    R.string.state_failed,
                    getString(R.string.private_unreadable),
                    R.string.retry,
                    this::refresh);
            return;
        }
        for (PrivateVideos.Entry entry : videos.all()) rows.addView(row(entry));
        if (rows.getChildCount() > 0) state.hide();
        else
            state.show(
                    R.drawable.ic_lock,
                    R.string.private_empty,
                    R.string.private_area_summary);
    }

    private View row(PrivateVideos.Entry entry) {
        LinearLayout row = box(false);
        row.setBackground(tile(palette.background(), 12));
        row.setMinimumHeight(dp(64));
        row.setFocusable(true);
        row.setPaddingRelative(dp(12), dp(6), dp(2), dp(6));
        ImageView kind = new ImageView(this);
        kind.setImageResource(entry.sealed() ? R.drawable.ic_lock : R.drawable.ic_link);
        kind.setColorFilter(entry.sealed() ? palette.accent() : palette.muted());
        row.addView(kind, dp(24), dp(24));
        LinearLayout texts = box(true);
        pad(texts, 12, 0);
        TextView name = heading(name(entry), 16);
        single(name);
        texts.addView(name, MATCH_PARENT, WRAP_CONTENT);
        String state =
                getString(entry.sealed() ? R.string.private_sealed : R.string.private_hidden);
        if (entry.size() > 0)
            state =
                    getString(
                            R.string.labeled,
                            state,
                            Formatter.formatShortFileSize(this, entry.size()));
        TextView note = text(state, 13, entry.sealed() ? palette.accent() : palette.muted());
        single(note);
        note.setPadding(0, dp(4), 0, 0);
        texts.addView(note, MATCH_PARENT, WRAP_CONTENT);
        flex(row, texts);
        row.addView(icon(R.drawable.ic_more, R.string.more, () -> options(entry)));
        row.setOnClickListener(v -> play(entry));
        return row;
    }

    private String name(PrivateVideos.Entry entry) {
        return entry.title().trim().isEmpty() ? getString(R.string.video) : entry.title();
    }

    private void play(PrivateVideos.Entry entry) {
        Privacy privacy = app().privacy;
        app().queue =
                privacy.videos.all().stream().map(privacy::address).collect(Collectors.toList());
        startActivity(
                new Intent(this, PlayerActivity.class)
                        .setAction(PlayerActivity.PRIVATE)
                        .setData(Uri.parse(privacy.address(entry))));
    }

    private void options(PrivateVideos.Entry entry) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        if (entry.sealed()) {
            labels.add(getString(R.string.private_export, GalleryFiles.folder(true)));
            actions.add(() -> export(entry));
            labels.add(getString(R.string.private_delete_copy));
            actions.add(() -> delete(entry));
        } else {
            labels.add(getString(R.string.private_return));
            actions.add(() -> app().privacy.show(entry, this::changed));
        }
        new AlertDialog.Builder(this)
                .setTitle(name(entry))
                .setItems(labels.toArray(new String[0]), (d, i) -> actions.get(i).run())
                .show();
    }

    private void changed(boolean worked) {
        if (isDestroyed()) return;
        if (!worked) toast(R.string.save_failed);
        refresh();
    }

    private void export(PrivateVideos.Entry entry) {
        if (!GalleryFiles.allowed(this)) {
            app().privacy.expect();
            toast(R.string.storage_needed);
            requestPermissions(
                    new String[] {android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    PERMISSION);
            return;
        }
        ProgressText progress = new ProgressText(this, R.string.private_exporting);
        app().privacy
                .export(
                        entry,
                        progress::show,
                        worked -> {
                            progress.close();
                            if (isDestroyed()) return;
                            toast(
                                    worked
                                            ? getString(
                                                    R.string.saved_in, GalleryFiles.folder(true))
                                            : getString(R.string.save_failed));
                        });
    }

    private void delete(PrivateVideos.Entry entry) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.private_delete_copy)
                .setMessage(getString(R.string.private_delete_copy_confirm, name(entry)))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.private_delete,
                        (d, b) -> app().privacy.drop(entry, this::changed))
                .show();
    }

    private void add() {
        if (!app().privacy.videos.ready()) {
            toast(R.string.private_unreadable);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.private_add)
                .setItems(
                        new String[] {
                            getString(R.string.private_from_library),
                            getString(R.string.private_from_files)
                        },
                        (d, i) -> {
                            if (i == 0) imports.library();
                            else files();
                        })
                .show();
    }

    private void files() {
        app().privacy.expect();
        try {
            startActivityForResult(
                    new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("*/*")
                            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                            .addFlags(
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),
                    FILES);
        } catch (ActivityNotFoundException none) {
            toast(R.string.files_unreadable);
        }
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == FILES && result == RESULT_OK && data != null) imports.files(data);
    }
}
