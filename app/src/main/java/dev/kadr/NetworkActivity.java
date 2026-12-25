package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import java.util.*;

/** Saved servers, servers in the local network, and their folders. */
public final class NetworkActivity extends Screen {
    private static final String SERVER = "server", IDS = "ids", TITLES = "titles";

    private record Step(String folder, String title) {}

    private final Deque<Step> path = new ArrayDeque<>();
    private Network network;
    private ServerFinder finder;
    private NetworkForms forms;
    private NetworkRows rows;
    private Task running = new Task();
    private long server;
    private int request;
    private List<Server> servers = List.of();
    private Set<Source.Capability> capabilities = Set.of();
    private TextView title, message;
    private Button retry;
    private ProgressBar waiting;
    private ImageButton back, more;
    private ListView list;
    private View add;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        network = app().network;
        finder = app().finders.create(this, this::found);
        forms = new NetworkForms(this, saved -> enter(saved));
        rows = new NetworkRows(this);
        LinearLayout root = box(true);
        LinearLayout header = box(false);
        pad(header, 6, 10);
        header.addView(back = icon(R.drawable.ic_back, R.string.back, this::onBackPressed));
        title = heading("", 22);
        single(title);
        pad(title, 10, 0);
        flex(header, title);
        header.addView(
                icon(
                        R.drawable.ic_download,
                        R.string.downloads,
                        () -> startActivity(new Intent(this, DownloadsActivity.class))));
        more = icon(R.drawable.ic_more, R.string.more, () -> folderMenu(path.element()));
        header.addView(more);
        root.addView(header, MATCH_PARENT, WRAP_CONTENT);
        FrameLayout body = new FrameLayout(this);
        list = new ListView(this);
        list.setAdapter(rows);
        list.setDivider(null);
        list.setOnItemClickListener((parent, v, i, id) -> rows.getItem(i).open().run());
        list.setOnItemLongClickListener(
                (parent, v, i, id) -> {
                    Runnable menu = rows.getItem(i).more();
                    if (menu != null) menu.run();
                    return menu != null;
                });
        body.addView(list);
        body.addView(notice(), new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER));
        flex(root, body);
        root.addView(add = addButton(), MATCH_PARENT, WRAP_CONTENT);
        setContentView(Navigation.frame(this, Destination.NETWORK, root));
        if (state != null) restore(state);
    }

    private View notice() {
        LinearLayout notice = box(true);
        pad(notice, 28, 20);
        waiting = new ProgressBar(this);
        notice.addView(waiting, dp(48), dp(48));
        message = text("", 15, palette.muted());
        message.setLineSpacing(dp(4), 1);
        pad(message, 0, 12);
        notice.addView(message, MATCH_PARENT, WRAP_CONTENT);
        retry = new Button(this);
        retry.setText(R.string.retry);
        retry.setMinHeight(dp(48));
        retry.setOnClickListener(v -> load());
        notice.addView(retry, WRAP_CONTENT, WRAP_CONTENT);
        return notice;
    }

    private View addButton() {
        LinearLayout actions = box(false);
        pad(actions, 16, 16);
        TextView button = heading(getString(R.string.network_add), 16);
        button.setTextColor(palette.onAccent());
        button.setMinHeight(dp(54));
        button.setBackground(tile(palette.accent(), 12));
        button.setFocusable(true);
        button.setOnClickListener(v -> forms.add());
        flex(actions, button);
        return actions;
    }

    private void restore(Bundle state) {
        server = state.getLong(SERVER);
        String[] ids = state.getStringArray(IDS), titles = state.getStringArray(TITLES);
        for (int i = 0; ids != null && titles != null && i < ids.length; i++)
            path.addLast(new Step(ids[i], titles[i]));
    }

    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putLong(SERVER, server);
        state.putStringArray(IDS, path.stream().map(Step::folder).toArray(String[]::new));
        state.putStringArray(TITLES, path.stream().map(Step::title).toArray(String[]::new));
    }

    protected void onStart() {
        super.onStart();
        load();
    }

    protected void onStop() {
        finder.stop();
        running.cancel();
        super.onStop();
    }

    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (path.isEmpty()) super.onBackPressed();
        else {
            path.pop();
            load();
        }
    }

    private void enter(Server server) {
        this.server = server.id();
        path.clear();
        enter(new Step(Source.ROOT, server.name()));
    }

    private void enter(Step step) {
        path.push(step);
        load();
    }

    /** Shows what is at the current place, as soon as it is known. */
    private void load() {
        running.cancel();
        int current = ++request;
        rows.show(server, List.of());
        notice(true, "", false);
        boolean home = path.isEmpty();
        title.setText(home ? getString(R.string.network) : path.element().title());
        back.setVisibility(home ? View.GONE : View.VISIBLE);
        add.setVisibility(home ? View.VISIBLE : View.GONE);
        more.setVisibility(View.GONE);
        if (home) finder.start();
        else finder.stop();
        if (home)
            running =
                    network.servers(
                            new Answer<>(current) {
                                void show(List<Server> found) {
                                    servers = found;
                                    showServers();
                                }
                            });
        else
            running =
                    network.list(
                            server,
                            path.element().folder(),
                            new Answer<>(current) {
                                void show(Network.Folder folder) {
                                    capabilities = folder.capabilities();
                                    showFolder(folder.entries());
                                }
                            });
    }

    /** Ignores what arrives after the user has moved on. */
    private abstract class Answer<T> implements NetworkListener<T> {
        private final int number;

        Answer(int number) {
            this.number = number;
        }

        abstract void show(T value);

        public void done(T value) {
            if (number != request || isDestroyed()) return;
            notice(false, "", false);
            show(value);
        }

        public void failed(SourceException failure) {
            if (number != request || isDestroyed()) return;
            notice(false, getString(NetworkTexts.failure(failure)), true);
        }
    }

    private void notice(boolean busy, String text, boolean again) {
        waiting.setVisibility(busy ? View.VISIBLE : View.GONE);
        message.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
        message.setText(text);
        retry.setVisibility(again ? View.VISIBLE : View.GONE);
    }

    private void found() {
        if (path.isEmpty() && waiting.getVisibility() == View.GONE) showServers();
    }

    private void showServers() {
        List<NetworkRow> shown = new ArrayList<>();
        for (Server each : servers)
            shown.add(
                    NetworkRow.of(
                            R.drawable.ic_server,
                            each.name(),
                            describe(each.kind(), each.address()),
                            () -> enter(each),
                            () -> serverMenu(each)));
        List<Found> others = new ArrayList<>(finder.found());
        others.removeIf(this::saved);
        if (!others.isEmpty()) shown.add(NetworkRow.heading(getString(R.string.network_found)));
        for (Found each : others)
            shown.add(
                    NetworkRow.of(
                            R.drawable.ic_server,
                            each.name(),
                            describe(each.kind(), each.address()),
                            () -> forms.add(each),
                            null));
        rows.show(server, shown);
        notice(false, shown.isEmpty() ? getString(R.string.network_empty) : "", false);
    }

    private boolean saved(Found found) {
        for (Server each : servers)
            if (each.kind() == found.kind() && each.address().startsWith(found.address())) return true;
        return false;
    }

    private String describe(ServerKind kind, String address) {
        return getString(NetworkTexts.kind(kind)) + " · " + Texts.ltr(this, kind.host(address));
    }

    private void showFolder(List<Entry> entries) {
        List<NetworkRow> shown = new ArrayList<>();
        Map<String, String> videos = new LinkedHashMap<>();
        for (Entry entry : entries)
            if (entry.kind() == Entry.Kind.VIDEO)
                videos.put(Network.address(server, entry), entry.title());
        for (Entry entry : entries) {
            Step step = new Step(entry.id(), entry.title());
            if (entry.folder())
                shown.add(
                        NetworkRow.of(
                                R.drawable.ic_directory,
                                entry.title(),
                                "",
                                        () -> enter(step),
                                        () -> folderMenu(step))
                                .with(entry.image()));
            else if (entry.kind() == Entry.Kind.VIDEO) shown.add(video(entry, videos));
        }
        more.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
        rows.show(server, shown);
        list.setSelection(0);
        if (shown.isEmpty()) notice(false, getString(R.string.network_folder_empty), false);
    }

    private NetworkRow video(Entry entry, Map<String, String> videos) {
        String address = Network.address(server, entry);
        Video known = app().library.get(address);
        long duration = entry.duration();
        long position = known == null ? 0 : known.position();
        // Other devices may have gone on watching.
        if (entry.progress() != null) position = entry.progress().position();
        if (duration == 0 && known != null) duration = known.duration();
        return new NetworkRow(
                R.drawable.ic_play,
                entry.title(),
                NetworkTexts.details(this, entry),
                position > 0 && duration > 0 ? (int) (100 * position / duration) : -1,
                entry.image(),
                () -> play(address, videos),
                () -> videoMenu(entry, videos));
    }

    private void play(String address, Map<String, String> videos) {
        app().library.visit(Map.of(address, videos.get(address)));
        network.remember(videos);
        app().queue = new ArrayList<>(videos.keySet());
        startActivity(new Intent(this, PlayerActivity.class).setData(Uri.parse(address)));
    }

    private void menu(String title, Map<Integer, Runnable> actions) {
        List<Runnable> all = new ArrayList<>(actions.values());
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setItems(
                        actions.keySet().stream().map(this::getString).toArray(String[]::new),
                        (dialog, i) -> all.get(i).run())
                .show();
    }

    private void videoMenu(Entry entry, Map<String, String> videos) {
        String address = Network.address(server, entry);
        Map<Integer, Runnable> actions = new LinkedHashMap<>();
        actions.put(
                R.string.watch_from_start,
                () -> {
                    app().library.visit(Map.of(address, entry.title()));
                    app().library.progress(address, 0, entry.duration());
                    play(address, videos);
                });
        if (capabilities.contains(Source.Capability.DOWNLOAD))
            actions.put(
                    R.string.download, () -> DownloadsActivity.add(this, address, entry.title()));
        actions.put(
                R.string.network_to_library,
                () -> {
                    app().library.add(address, entry.title());
                    toast(R.string.network_added);
                });
        menu(entry.title(), actions);
    }

    private void folderMenu(Step folder) {
        menu(folder.title(), Map.of(R.string.network_folder_to_library, () -> scan(folder)));
    }

    private void scan(Step folder) {
        Task[] task = new Task[1];
        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle(folder.title())
                        .setMessage(R.string.searching_folder)
                        .setNegativeButton(R.string.cancel, null)
                        .setOnDismissListener(d -> task[0].cancel())
                        .create();
        task[0] =
                network.scan(
                        server,
                        folder.folder(),
                        new NetworkListener<>() {
                            public void done(Map<String, String> videos) {
                                app().library.addAll(videos);
                                if (isDestroyed()) return;
                                dialog.dismiss();
                                int count = videos.size();
                                toast(
                                        count == 0
                                                ? getString(R.string.folder_empty)
                                                : getResources()
                                                        .getQuantityString(
                                                                R.plurals.videos_found, count, count));
                            }

                            public void failed(SourceException failure) {
                                if (isDestroyed() || !dialog.isShowing()) return;
                                dialog.dismiss();
                                toast(NetworkTexts.failure(failure));
                            }
                        });
        dialog.show();
    }

    private void serverMenu(Server server) {
        Map<Integer, Runnable> actions = new LinkedHashMap<>();
        actions.put(R.string.network_change, () -> forms.change(server));
        actions.put(R.string.remove, () -> remove(server));
        menu(server.name(), actions);
    }

    private void remove(Server server) {
        new AlertDialog.Builder(this)
                .setTitle(server.name())
                .setMessage(R.string.network_remove_hint)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.remove, (dialog, which) -> forget(server))
                .show();
    }

    /** Videos in the library would be unreachable without their server. */
    private void forget(Server server) {
        for (Video video : app().library.list("", false)) {
            SourceAddress address = SourceAddress.parse(video.uri());
            if (address == null || address.server() != server.id()) continue;
            app().forget(video.uri());
        }
        network.remove(
                server,
                new NetworkListener<>() {
                    public void done(Boolean removed) {
                        if (!isDestroyed()) load();
                    }

                    public void failed(SourceException failure) {
                        if (!isDestroyed()) toast(NetworkTexts.failure(failure));
                    }
                });
    }
}
