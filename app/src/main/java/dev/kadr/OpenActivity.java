package dev.kadr;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.*;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;

/** Opens files, links and playlists from other apps and disappears again. */
public final class OpenActivity extends Screen {
    private final ExecutorService worker = Workers.single();
    private Documents documents;

    /** A video that is shown to the library when it starts. */
    private record Item(String uri, String title) {}

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getTheme().applyStyle(R.style.SeeThrough, true);
        documents = new Documents(getContentResolver());
        if (HomeRow.WATCH.equals(getIntent().getAction())) {
            HomeRow.open(this);
            return;
        }
        Shared shared = Shared.of(this, getIntent());
        if (shared.files().isEmpty() && shared.text().contains("#EXTINF")) {
            ChannelLists.open(this, shared.text());
            finish();
        } else if (!shared.files().isEmpty()) files(shared);
        else if (!shared.links().isEmpty()) links(shared);
        else {
            toast(R.string.open_unsupported);
            finish();
        }
    }

    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }

    private void files(Shared shared) {
        if (!app().settings.get(HistoryPreferences.INCOGNITO))
            for (Uri uri : shared.files()) documents.keep(uri);
        Uri first = shared.files().get(0);
        if (shared.files().size() == 1) {
            String title = documents.title(first);
            if (Links.isPlaylist(title, getIntent().getType())) list(first, title);
            else play(List.of(new Item(first.toString(), title)), true);
            return;
        }
        waiting();
        worker.execute(
                () -> {
                    List<Item> items = new ArrayList<>();
                    for (Uri uri : shared.files())
                        items.add(new Item(uri.toString(), documents.title(uri)));
                    deliver(() -> play(items, true));
                });
    }

    private void links(Shared shared) {
        List<Item> items = new ArrayList<>();
        for (String link : shared.links()) items.add(new Item(link, title(shared, link)));
        String first = items.get(0).uri();
        if (items.size() == 1 && Links.isPlaylist(first)) list(Uri.parse(first), items.get(0).title());
        else play(items, false);
    }

    private static String title(Shared shared, String link) {
        return shared.links().size() == 1 && !shared.title().isEmpty()
                ? shared.title()
                : PlaylistMatcher.title(link);
    }

    private void waiting() {
        FrameLayout stage = new FrameLayout(this);
        ProgressBar progress = new ProgressBar(this);
        progress.setBackground(tile(palette.surface(), 12));
        pad(progress, 16, 16);
        stage.addView(progress, new FrameLayout.LayoutParams(dp(80), dp(80), Gravity.CENTER));
        setContentView(stage);
    }

    private void deliver(Runnable action) {
        runOnUiThread(
                () -> {
                    if (!isFinishing() && !isDestroyed()) action.run();
                });
    }

    /** Finds out what kind of list it is, because their names do not tell. */
    private void list(Uri uri, String title) {
        waiting();
        worker.execute(
                () -> {
                    try {
                        RemoteText.Loaded loaded = RemoteText.read(getContentResolver(), uri);
                        PlaylistReader.Kind kind = PlaylistReader.kind(loaded.text());
                        PlaylistFile list =
                                kind == PlaylistReader.Kind.HLS
                                                || kind == PlaylistReader.Kind.CHANNELS
                                        ? new PlaylistFile("", List.of())
                                        : PlaylistReader.read(loaded.text());
                        deliver(() -> open(uri, title, kind, list, loaded.address()));
                    } catch (IOException unreadable) {
                        deliver(() -> open(uri, title, PlaylistReader.Kind.UNKNOWN, null, ""));
                    }
                });
    }

    private void open(
            Uri uri, String title, PlaylistReader.Kind kind, PlaylistFile list, String base) {
        boolean file = "content".equals(uri.getScheme());
        boolean unknown = kind == PlaylistReader.Kind.UNKNOWN;
        // An address with a login must not end up in the library, where it is not encrypted.
        if (kind == PlaylistReader.Kind.CHANNELS
                || unknown && !file && Links.confidential(uri.toString())) {
            ChannelLists.open(this, uri);
            finish();
        } else if (kind == PlaylistReader.Kind.HLS || unknown && !file)
            // The player explains why an address cannot be reached.
            play(List.of(new Item(uri.toString(), title)), file);
        else if (unknown && list == null) fail();
        else app().library.whenReady(() -> play(list, base));
    }

    private void fail() {
        toast(R.string.playlist_unreadable);
        finish();
    }

    private void play(PlaylistFile list, String base) {
        if (isFinishing() || isDestroyed()) return;
        PlaylistMatcher.Result found =
                new PlaylistMatcher(app().library, app().files).match(list, base);
        if (found.uris().isEmpty()) {
            fail();
            return;
        }
        if (found.skipped() > 0)
            toast(
                    getResources()
                            .getQuantityString(
                                    R.plurals.playlist_skipped, found.skipped(), found.skipped()));
        app().library.visit(found.streams());
        play(found.uris().get(0), found.uris());
        finish();
    }

    /**
     * @param granted whether the player needs the permission this screen was given
     */
    private void play(List<Item> items, boolean granted) {
        Map<String, String> titles = new LinkedHashMap<>();
        for (Item item : items) titles.put(item.uri(), item.title());
        app().library.visit(titles);
        app().queue = new ArrayList<>(titles.keySet());
        Intent player =
                new Intent(this, PlayerActivity.class).setData(Uri.parse(app().queue.get(0)));
        if (granted) {
            ClipData clips = ClipData.newRawUri("", player.getData());
            for (String uri : app().queue.subList(1, app().queue.size()))
                clips.addItem(new ClipData.Item(Uri.parse(uri)));
            player.setClipData(clips);
            player.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        try {
            startActivity(player);
        } catch (SecurityException denied) {
            toast(R.string.files_unreadable);
        }
        finish();
    }
}
