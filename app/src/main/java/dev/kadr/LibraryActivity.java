package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.*;

import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.util.*;
import java.util.stream.Collectors;

/** Puts the parts of the library together and keeps what is chosen on the screen. */
public final class LibraryActivity extends Screen {
    private static final int SHELF = 12;
    private static final String FILTER = "filter", FOLDER = "folder", PATH = "path";
    private final Set<String> selection = new LinkedHashSet<>();
    private final Runnable synced = this::synced;
    private final Runnable recognized = this::refresh;
    private Library library;
    private Catalog catalog;
    private Filter filter = Filter.NONE;
    private Catalog.Place place = Catalog.Place.ROOT;
    private List<Video> visible = List.of();
    private LibraryHeader header;
    private LibraryAdapter rows;
    private LibraryDialogs dialogs;
    private LibraryImport imports;
    private PlaylistDialogs playlists;
    private SwipeRefreshLayout pull;
    private RecyclerView list;
    private ScrollView empty;
    private TextView title, hint, incognito;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        library = app().library;
        catalog = new Catalog(library, app().files);
        playlists = new PlaylistDialogs(this);
        dialogs = new LibraryDialogs(this);
        imports = new LibraryImport(this);
        restore(state);
        LinearLayout root = box(true);
        header = new LibraryHeader(this, root, new HeaderActions());
        incognito = heading(getString(R.string.incognito_on), 14);
        incognito.setTextColor(MINT);
        incognito.setMinHeight(dp(48));
        incognito.setFocusable(true);
        incognito.setBackground(tile(PANEL, 0));
        pad(incognito, 16, 6);
        incognito.setOnClickListener(
                v -> {
                    app().settings.set(HistoryPreferences.INCOGNITO, false);
                    refresh();
                });
        root.addView(incognito, MATCH_PARENT, WRAP_CONTENT);
        flex(root, body());
        root.addView(actions(), MATCH_PARENT, WRAP_CONTENT);
        setContentView(Navigation.frame(this, Destination.LIBRARY, root));
        app().sync.listen(synced);
        app().metadata.listen(recognized);
        library.whenReady(this::refresh);
        app().sync.start();
        if (!app().crashes.mention(this)) app().updates.check();
        if (state == null) LastChannel.start(this);
    }

    private void restore(Bundle state) {
        if (state == null) return;
        Filter saved = Filter.decode(state.getString(FILTER));
        if (saved != null) filter = saved;
        place = new Catalog.Place(state.getString(FOLDER, ""), state.getString(PATH, ""));
    }

    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString(FILTER, filter.encode());
        state.putString(FOLDER, place.folder());
        state.putString(PATH, place.path());
    }

    private View body() {
        FrameLayout body = new FrameLayout(this);
        list = new RecyclerView(this);
        list.setFocusable(false);
        rows = new LibraryAdapter(this, new RowActions());
        list.setLayoutManager(rows.layout(this));
        list.setItemAnimator(null);
        list.setAdapter(rows);
        body.addView(list, MATCH_PARENT, MATCH_PARENT);
        LinearLayout texts = box(true);
        texts.addView(new FilmArt(this), MATCH_PARENT, dp(182));
        title = heading("", 24);
        pad(title, 10, 14);
        texts.addView(title);
        hint = text("", 15, MUTED);
        hint.setLineSpacing(dp(4), 1);
        pad(hint, 18, 0);
        texts.addView(hint);
        empty = new Scroller(this);
        empty.setFillViewport(true);
        empty.addView(texts);
        body.addView(empty);
        pull = new SwipeRefreshLayout(this);
        pull.setColorSchemeColors(INK);
        pull.setProgressBackgroundColorSchemeColor(MINT);
        pull.setOnChildScrollUpCallback(
                (layout, child) ->
                        (empty.isShown() ? empty : list).canScrollVertically(-1));
        pull.setOnRefreshListener(() -> app().sync.refresh());
        pull.addView(body);
        return pull;
    }

    private View actions() {
        LinearLayout actions = box(false);
        pad(actions, 16, 10);
        TextView open = heading(getString(R.string.open_video), 16);
        open.setTextColor(INK);
        open.setMinHeight(dp(54));
        open.setBackground(tile(MINT, 18));
        open.setOnClickListener(v -> imports.files());
        flex(actions, open);
        ImageButton folder = icon(R.drawable.ic_folder, R.string.add_folder, imports::folder);
        ImageButton link = icon(R.drawable.ic_link, R.string.open_link, dialogs::link);
        for (ImageButton button : new ImageButton[] {folder, link}) {
            button.setBackground(tile(PANEL, 18));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(54), dp(54));
            size.setMarginStart(dp(10));
            actions.addView(button, size);
        }
        return actions;
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        imports.result(request, result, data);
        playlists.result(request, result, data);
    }

    /** Leaves search and filters, so that new videos can be seen. */
    void showAll() {
        filter = Filter.NONE;
        if (!header.closeSearch()) refresh();
    }

    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    boolean search() {
        if (selection.isEmpty()) header.openSearch();
        return selection.isEmpty();
    }

    protected void onDestroy() {
        app().sync.unlisten(synced);
        app().metadata.unlisten(recognized);
        imports.close();
        playlists.close();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!selection.isEmpty()) endSelection();
        else if (header.closeSearch()) return;
        else if (!place.equals(Catalog.Place.ROOT) && mode() == LibraryPreferences.View.FOLDERS)
            enter(place.parent());
        else super.onBackPressed();
    }

    private void synced() {
        if (!app().sync.running()) pull.setRefreshing(false);
        refresh();
    }

    private LibraryPreferences.View mode() {
        return app().settings.get(LibraryPreferences.VIEW);
    }

    void refresh() {
        selection.removeIf(uri -> library.get(uri) == null);
        incognito.setVisibility(
                app().settings.get(HistoryPreferences.INCOGNITO) ? View.VISIBLE : View.GONE);
        String query = header.search.getText().toString().trim();
        LibraryPreferences.View mode = mode();
        List<Video> found =
                catalog.find(
                        query,
                        filter,
                        app().settings.get(Preferences.SORT),
                        video -> Texts.title(this, video));
        List<Object> items = new ArrayList<>();
        if (mode == LibraryPreferences.View.FOLDERS && query.isEmpty()) folders(items, found);
        else visible = found;
        if (query.isEmpty() && filter.equals(Filter.NONE) && !isInside()) shelves(items);
        if (mode == LibraryPreferences.View.POSTERS)
            items.addAll(app().metadata.titles().group(visible));
        else items.addAll(visible);
        rows.show(items, mode == LibraryPreferences.View.GRID);
        header.show(filter, mode, selection.size(), allStarred());
        title.setText(
                !query.isEmpty()
                        ? R.string.search_empty
                        : filter.active()
                                ? R.string.filter_empty
                                : filter.favorites()
                                        ? R.string.favorites_empty
                                        : R.string.library_title);
        hint.setText(
                !query.isEmpty()
                        ? R.string.search_hint
                        : filter.active()
                                ? R.string.filter_empty_hint
                                : filter.favorites()
                                        ? R.string.favorites_hint
                                        : R.string.library_hint);
        list.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        empty.setVisibility(
                !items.isEmpty()
                        ? View.GONE
                        : library.ready() ? View.VISIBLE : View.INVISIBLE);
    }

    private boolean isInside() {
        return mode() == LibraryPreferences.View.FOLDERS && !place.equals(Catalog.Place.ROOT);
    }

    private void folders(List<Object> items, List<Video> found) {
        if (app().files.folder(place.folder()) == null) place = Catalog.Place.ROOT;
        if (isInside()) items.add(new LibraryAdapter.Up(place.parent(), catalog.name(place)));
        Catalog.Listing listing = catalog.list(place, found);
        items.addAll(listing.directories());
        visible = listing.videos();
    }

    private void shelves(List<Object> items) {
        List<Video> started = catalog.started(SHELF), added = catalog.added(SHELF);
        List<Object> shelves = new ArrayList<>();
        if (!started.isEmpty())
            shelves.add(new LibraryAdapter.Shelf(R.string.shelf_started, started));
        if (!added.isEmpty()) shelves.add(new LibraryAdapter.Shelf(R.string.shelf_added, added));
        items.addAll(0, shelves);
    }

    private void enter(Catalog.Place target) {
        place = target;
        refresh();
        list.scrollToPosition(0);
    }

    private void select(String uri) {
        if (!selection.remove(uri)) selection.add(uri);
        refresh();
    }

    private void endSelection() {
        selection.clear();
        refresh();
    }

    private boolean allStarred() {
        return !selection.isEmpty()
                && selection.stream().allMatch(uri -> library.get(uri).favorite());
    }

    private final class RowActions implements LibraryAdapter.Actions {
        public void open(Video video) {
            if (!selection.isEmpty()) select(video.uri());
            else if (app().files.get(video.uri()).missing()) dialogs.missing(video);
            else play(video.uri(), queue(video));
        }

        private List<String> queue(Video first) {
            List<String> queue =
                    visible.stream()
                            .map(Video::uri)
                            .filter(uri -> !app().files.get(uri).missing())
                            .collect(Collectors.toList());
            // A shelf can offer videos from other folders.
            return queue.contains(first.uri()) ? queue : List.of(first.uri());
        }

        public void hold(Video video) {
            select(video.uri());
        }

        public void star(Video video) {
            library.star(video.uri());
            refresh();
        }

        public void enter(Catalog.Place target) {
            LibraryActivity.this.enter(target);
        }

        public void hold(Catalog.Directory directory) {
            if (!directory.place().path().isEmpty()) return;
            MediaFolder folder = app().files.folder(directory.place().folder());
            if (folder != null) dialogs.leave(folder);
        }

        public void open(Titles.Title title) {
            if (selection.isEmpty()) WorkActivity.open(LibraryActivity.this, title);
            else hold(title);
        }

        public void hold(Titles.Title title) {
            List<String> uris = new ArrayList<>();
            for (Titles.Part part : title.parts()) uris.add(part.video().uri());
            if (!selection.removeAll(uris)) selection.addAll(uris);
            refresh();
        }

        public boolean selected(String uri) {
            return selection.contains(uri);
        }
    }

    private final class HeaderActions implements LibraryHeader.Actions {
        public void playlists() {
            playlists.browse();
        }

        public void filter() {
            FilterDialog.show(
                    LibraryActivity.this,
                    filter,
                    changed -> {
                        filter = changed;
                        refresh();
                    },
                    playlists::create);
        }

        public void sort() {
            dialogs.sort();
        }

        public void view() {
            dialogs.view();
        }

        public void favorites(boolean only) {
            filter = filter.withFavorites(only);
            refresh();
        }

        public void search(String query) {
            refresh();
        }

        public void endSelection() {
            LibraryActivity.this.endSelection();
        }

        public void selectAll() {
            for (Video video : visible) selection.add(video.uri());
            refresh();
        }

        public void selectionToPlaylist() {
            playlists.add(new ArrayList<>(selection), LibraryActivity.this::endSelection);
        }

        public void starSelection() {
            boolean remove = allStarred();
            for (String uri : selection)
                if (library.get(uri).favorite() == remove) library.star(uri);
            endSelection();
        }

        public void removeSelection() {
            dialogs.remove(selection, LibraryActivity.this::endSelection);
        }

        public void restartSelected() {
            Video video = library.get(selection.iterator().next());
            selection.clear();
            if (app().files.get(video.uri()).missing()) {
                refresh();
                dialogs.missing(video);
                return;
            }
            library.progress(video.uri(), 0, video.duration());
            play(video.uri(), List.of(video.uri()));
        }
    }
}
