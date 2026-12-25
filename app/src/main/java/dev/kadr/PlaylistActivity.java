package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

/** One playlist: play, rearrange, rename, copy, export and delete it. */
public final class PlaylistActivity extends Screen {
    private static final String NAME = "name", FORMAT = "format";
    private static final int EXPORT = 1;
    private final ExecutorService worker = Workers.single();
    private Playlists lists;
    private SmartPlaylists smart;
    private String name;
    private PlaylistFile.Format format = PlaylistFile.Format.M3U;
    private TextView title, summary;
    private OrderList order;
    private LinearLayout actions;
    private StateView empty;

    static void open(Screen screen, String name) {
        screen.startActivity(new Intent(screen, PlaylistActivity.class).putExtra(NAME, name));
    }

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        lists = app().playlists;
        smart = app().smart;
        name = getIntent().getStringExtra(NAME);
        if (state != null) {
            name = state.getString(NAME);
            format = PlaylistFile.Format.valueOf(state.getString(FORMAT));
        }
        LinearLayout root = box(true);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        LinearLayout names = box(true);
        pad(names, 10, 0);
        title = heading(name, 20);
        single(title);
        names.addView(title, MATCH_PARENT, WRAP_CONTENT);
        summary = text("", 13, palette.muted());
        single(summary);
        summary.setPadding(0, dp(4), 0, 0);
        names.addView(summary, MATCH_PARENT, WRAP_CONTENT);
        flex(header, names);
        header.addView(icon(R.drawable.ic_more, R.string.more, this::menu));
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        order = new OrderList(this, new Actions());
        FrameLayout body = new FrameLayout(this);
        body.addView(order.view);
        empty = new StateView(this);
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
        flex(root, body);
        actions = box(false);
        pad(actions, 16, 12);
        TextView play = button(R.string.playlist_play, palette.accent(), palette.onAccent());
        play.setOnClickListener(v -> play(false));
        flex(actions, play);
        TextView shuffle = button(R.string.playlist_shuffle, palette.surface(), palette.text());
        shuffle.setOnClickListener(v -> play(true));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        size.setMarginStart(dp(10));
        actions.addView(shuffle, size);
        root.addView(actions, MATCH_PARENT, WRAP_CONTENT);
        safeArea(root);
        setContentView(root);
    }

    private TextView button(int label, int color, int ink) {
        TextView button = heading(getString(label), 16);
        button.setTextColor(ink);
        button.setMinHeight(dp(54));
        button.setBackground(tile(color, 12));
        return button;
    }

    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(NAME, name);
        state.putString(FORMAT, format.name());
    }

    protected void onStart() {
        super.onStart();
        app().library.whenReady(this::refresh);
    }

    protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }

    private Filter rule() {
        return smart.get(name);
    }

    private List<String> uris() {
        if (rule() == null)
            return lists.items(name).stream()
                    .filter(uri -> !app().iptv.parental.hides(uri))
                    .collect(Collectors.toList());
        return new Catalog(app().library, app().files)
                .find(
                        "",
                        rule(),
                        app().settings.get(Preferences.SORT),
                        video -> Texts.title(this, video))
                .stream()
                .map(Video::uri)
                .collect(Collectors.toList());
    }

    private void refresh() {
        List<String> uris = uris();
        title.setText(name);
        String count =
                getResources().getQuantityString(R.plurals.videos, uris.size(), uris.size());
        summary.setText(
                rule() == null ? count : count + " · " + FilterTexts.summary(this, rule()));
        // Rearranging only a part would drop the rest.
        boolean complete = rule() == null && uris.size() == lists.items(name).size();
        order.show(uris, "", complete);
        actions.setVisibility(uris.isEmpty() ? View.GONE : View.VISIBLE);
        if (!uris.isEmpty()) empty.hide();
        else
            empty.show(
                    R.drawable.ic_queue,
                    R.string.state_empty_list,
                    rule() == null ? R.string.state_empty_list_hint : R.string.filter_empty,
                    R.string.films_to_library,
                    () -> Navigation.open(this, Destination.LIBRARY));
    }

    private void play(boolean shuffled) {
        List<String> queue =
                uris().stream()
                        .filter(uri -> !app().files.get(uri).missing())
                        .collect(Collectors.toList());
        if (queue.isEmpty()) {
            toast(R.string.playlist_nothing_to_play);
            return;
        }
        if (shuffled) Collections.shuffle(queue);
        play(queue.get(0), queue);
    }

    private final class Actions implements OrderList.Actions {
        public void open(String uri) {
            if (app().files.get(uri).missing()) toast(R.string.file_missing);
            else play(uri, uris());
        }

        public void arranged(List<String> changed) {
            lists.arrange(name, changed);
        }

        public void remove(String uri) {
            lists.remove(name, uri);
            if (lists.exists(name)) refresh();
            else finish(); // Empty playlists are not kept.
        }
    }

    private void menu() {
        List<Integer> labels =
                new ArrayList<>(
                        List.of(
                                R.string.playlist_rename,
                                R.string.playlist_duplicate,
                                R.string.playlist_export,
                                R.string.playlist_delete));
        if (rule() != null) labels.add(0, R.string.playlist_edit_rule);
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setItems(
                        labels.stream().map(this::getString).toArray(String[]::new),
                        (d, i) -> run(labels.get(i)))
                .show();
    }

    private void run(int label) {
        if (label == R.string.playlist_edit_rule)
            FilterDialog.show(
                    this,
                    rule(),
                    changed -> {
                        smart.put(name, changed);
                        refresh();
                    },
                    null);
        else if (label == R.string.playlist_rename)
            NameDialog.show(this, label, name, R.string.save, this::rename);
        else if (label == R.string.playlist_duplicate)
            NameDialog.show(
                    this,
                    label,
                    getString(R.string.playlist_copy_name, name),
                    R.string.playlist_create,
                    this::duplicate);
        else if (label == R.string.playlist_export) chooseFormat();
        else delete();
    }

    private void rename(String changed) {
        if (rule() == null ? lists.rename(name, changed) : smart.rename(name, changed))
            name = changed;
        refresh();
    }

    private void duplicate(String copy) {
        if (lists.exists(copy) || smart.exists(copy)) {
            toast(R.string.playlist_name_taken);
            return;
        }
        if (rule() == null) lists.duplicate(name, copy);
        else smart.put(copy, rule());
        open(this, copy);
        finish();
    }

    private void delete() {
        new AlertDialog.Builder(this)
                .setTitle(name)
                .setMessage(R.string.playlist_delete_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(
                        R.string.playlist_delete,
                        (d, button) -> {
                            if (rule() == null) lists.delete(name);
                            else smart.delete(name);
                            finish();
                        })
                .show();
    }

    private void chooseFormat() {
        Choice.show(
                this,
                R.string.playlist_export,
                Arrays.asList(PlaylistFile.Format.values()),
                format,
                PlaylistFile.Format::name,
                chosen -> {
                    format = chosen;
                    String file = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
                    try {
                        startActivityForResult(
                                new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                        .addCategory(Intent.CATEGORY_OPENABLE)
                                        .setType(chosen.mime)
                                        .putExtra(
                                                Intent.EXTRA_TITLE,
                                                file + "." + chosen.extension),
                                EXPORT);
                    } catch (ActivityNotFoundException none) {
                        toast(R.string.playlist_export_failed);
                    }
                });
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT || result != RESULT_OK || data == null || data.getData() == null)
            return;
        Uri target = data.getData();
        app().library.whenReady(() -> export(target));
    }

    private void export(Uri target) {
        String text =
                PlaylistWriter.write(
                        new PlaylistMatcher(app().library, app().files).export(name, uris()),
                        format);
        worker.execute(
                () -> {
                    int message = R.string.playlist_exported;
                    try (OutputStream out = getContentResolver().openOutputStream(target, "wt")) {
                        if (out == null) throw new IOException("No access");
                        out.write(text.getBytes(StandardCharsets.UTF_8));
                    } catch (IOException | RuntimeException failed) {
                        message = R.string.playlist_export_failed;
                    }
                    int shown = message;
                    runOnUiThread(() -> toast(shown));
                });
    }
}
