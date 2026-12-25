package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;

import androidx.recyclerview.widget.*;

import dev.kadr.iptv.Group;

import java.util.*;

/** Films and series wherever they come from: recognized files and catalogues of the TV sources. */
public final class FilmsActivity extends Screen {
    private static final String TAB = "tab", SHELF = "shelf", QUERY = "query";
    private static final long TYPING = 250;
    private static final int GROUPS = 2000;
    private static final int[] TABS = {
        R.string.films_all, R.string.iptv_movies_tab, R.string.iptv_series_tab
    };
    private static final IptvKind[] KINDS = {IptvKind.MOVIE, IptvKind.SERIES};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private final TextView[] tabs = new TextView[TABS.length];
    private Iptv iptv;
    private EntryMenus menus;
    private TextView title;
    private ImageButton back;
    private LinearLayout choices;
    private EditText search;
    private RecyclerView list, all;
    private FilmShelves shelves;
    private PosterGrid grid;
    private StateView state;
    private FilmShelf open;
    private String wanted;
    private int tab, generation;

    /** What the TV sources offer, or why there is nothing. */
    private record Offer(List<FilmShelf> shelves, IptvSourceInfo failed, boolean any) {}

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        iptv = app().iptv;
        menus = new EntryMenus(this, refresh, null);
        LinearLayout root = box(true);
        root.addView(header(), MATCH_PARENT, WRAP_CONTENT);
        search = new EditText(this);
        search.setHint(R.string.films_search);
        search.setSingleLine();
        search.setVisibility(View.GONE);
        pad(search, 20, 12);
        root.addView(new VoiceField(this, search), MATCH_PARENT, WRAP_CONTENT);
        root.addView(choices = choices(), MATCH_PARENT, WRAP_CONTENT);
        flex(root, body());
        setContentView(Navigation.frame(this, Destination.FILMS, root));
        if (saved != null) {
            tab = saved.getInt(TAB);
            wanted = saved.getString(SHELF);
            String query = saved.getString(QUERY);
            if (query != null) {
                search.setText(query);
                search.setVisibility(View.VISIBLE);
            }
        }
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        handler.removeCallbacks(refresh);
                        handler.postDelayed(refresh, TYPING);
                    }
                });
        app().metadata.listen(refresh);
        mark();
        state.loading();
    }

    protected void onSaveInstanceState(Bundle saved) {
        super.onSaveInstanceState(saved);
        saved.putInt(TAB, tab);
        if (open != null) saved.putString(SHELF, open.key());
        if (search.getVisibility() == View.VISIBLE)
            saved.putString(QUERY, search.getText().toString());
    }

    private View header() {
        LinearLayout row = box(false);
        row.setPaddingRelative(dp(6), dp(8), dp(4), dp(4));
        back = icon(R.drawable.ic_back, R.string.back, this::onBackPressed);
        back.setVisibility(View.GONE);
        row.addView(back);
        title = heading(getString(R.string.films), 24);
        single(title);
        // Some languages need two lines.
        title.setSingleLine(false);
        title.setMaxLines(large() ? 4 : 2);
        Spoken.heading(title);
        pad(title, 12, 8);
        flex(row, title);
        row.addView(icon(R.drawable.ic_search, R.string.search, this::toggleSearch));
        row.addView(
                icon(
                        R.drawable.ic_list,
                        R.string.films_groups,
                        () -> startActivity(LiveActivity.films(this))));
        return row;
    }

    private LinearLayout choices() {
        LinearLayout row = box(false);
        pad(row, 14, 4);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            tabs[i] = heading(getString(TABS[i]), 15);
            tabs[i].setMinHeight(dp(48));
            tabs[i].setFocusable(true);
            tabs[i].setOnClickListener(
                    v -> {
                        tab = index;
                        mark();
                        list.scrollToPosition(0);
                        refresh();
                    });
            flex(row, tabs[i]);
        }
        return row;
    }

    private void mark() {
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setBackground(tile(i == tab ? palette.surface() : palette.background(), 12));
            tabs[i].setTextColor(i == tab ? palette.accent() : palette.muted());
            tabs[i].setSelected(i == tab);
        }
    }

    private View body() {
        FrameLayout body = new FrameLayout(this);
        shelves = new FilmShelves(this, new Cards(), this::open);
        list = pane(body, shelves, new LinearLayoutManager(this), R.id.film_shelves);
        list.setPadding(0, 0, 0, dp(20));
        grid = new PosterGrid(this, new Cards(), Navigation.contentWidth(this), () -> {});
        all = pane(body, grid, grid.layout(), R.id.film_grid);
        all.setPadding(dp(12), dp(4), dp(12), dp(20));
        all.setVisibility(View.GONE);
        state = new StateView(this);
        body.addView(state, MATCH_PARENT, MATCH_PARENT);
        return body;
    }

    private RecyclerView pane(
            FrameLayout body,
            RecyclerView.Adapter<?> content,
            RecyclerView.LayoutManager layout,
            int id) {
        RecyclerView view = new RecyclerView(this);
        view.setId(id);
        view.setFocusable(false);
        view.setItemAnimator(null);
        view.setClipToPadding(false);
        view.setLayoutManager(layout);
        content.setStateRestorationPolicy(
                RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        view.setAdapter(content);
        body.addView(view, MATCH_PARENT, MATCH_PARENT);
        return view;
    }

    protected void onResume() {
        super.onResume();
        iptv.parental.load(refresh);
        app().library.whenReady(refresh);
    }

    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        app().metadata.unlisten(refresh);
        super.onDestroy();
    }

    private String query() {
        return search.getText().toString().trim();
    }

    private boolean wants(IptvKind kind) {
        return tab == 0 || KINDS[tab - 1] == kind;
    }

    private void refresh() {
        if (isDestroyed() || !app().library.ready()) return;
        int current = ++generation;
        String query = query();
        TitleShelves known =
                new TitleShelves(app().metadata.titles().group(app().library.list("", false)));
        List<FilmShelf> own = query.isEmpty() ? library(known) : found(known, query);
        List<FilmShelf> candidates = query.isEmpty() ? lists() : searches(query);
        boolean locked = iptv.parental.listed();
        iptv.sources(
                sources ->
                        iptv.read(
                                catalog -> offer(catalog, sources, candidates, query, locked),
                                new Offer(List.of(), null, false),
                                offer -> {
                                    if (current == generation && !isDestroyed())
                                        show(own, offer);
                                }));
    }

    private List<FilmShelf> library(TitleShelves known) {
        List<FilmShelf> result = new ArrayList<>();
        List<Titles.Title> started = new ArrayList<>(known.started());
        started.removeIf(title -> !wants(kind(title)));
        if (!started.isEmpty())
            result.add(FilmShelf.started(getString(R.string.film_continue), started));
        add(result, "library movies", R.string.films_library, IptvKind.MOVIE, known.films());
        add(result, "library series", R.string.films_library_series, IptvKind.SERIES, known.series());
        return result;
    }

    private static IptvKind kind(Titles.Title title) {
        return title.series() ? IptvKind.SERIES : IptvKind.MOVIE;
    }

    private void add(
            List<FilmShelf> to, String key, int name, IptvKind kind, List<Titles.Title> titles) {
        if (wants(kind) && !titles.isEmpty())
            to.add(FilmShelf.library(key, getString(name), titles));
    }

    private List<FilmShelf> found(TitleShelves known, String query) {
        List<Titles.Title> found = known.find(query);
        found.removeIf(title -> !wants(kind(title)));
        return found.isEmpty()
                ? List.of()
                : List.of(
                        FilmShelf.library(
                                "found", getString(R.string.settings_library), found));
    }

    /** What the user has put together himself, then what is new. */
    private List<FilmShelf> lists() {
        List<FilmShelf> result = new ArrayList<>();
        for (IptvKind kind : KINDS) {
            IptvFilter every = IptvFilter.of(kind);
            result.add(list("continue ", kind, R.string.film_continue, every.shelf(IptvShelf.CONTINUE)));
            result.add(list("watchlist ", kind, R.string.film_watchlist, every.shelf(IptvShelf.WATCHLIST)));
            result.add(list("favorites ", kind, R.string.favorites, every.onlyFavorites()));
        }
        for (IptvKind kind : KINDS)
            result.add(
                    list(
                            "new ",
                            kind,
                            R.string.shelf_added,
                            IptvFilter.of(kind).sorted(IptvOrder.NEWEST)));
        result.removeIf(shelf -> !wants(shelf.filter().kind()));
        return result;
    }

    private FilmShelf list(String key, IptvKind kind, int name, IptvFilter filter) {
        String label =
                tab == 0
                        ? getString(R.string.filter_row, getString(name), name(kind))
                        : getString(name);
        return FilmShelf.catalogue(key + kind, label, filter);
    }

    private String name(IptvKind kind) {
        return getString(
                kind == IptvKind.MOVIE ? R.string.iptv_movies_tab : R.string.iptv_series_tab);
    }

    private List<FilmShelf> searches(String query) {
        List<FilmShelf> result = new ArrayList<>();
        for (IptvKind kind : KINDS)
            if (wants(kind))
                result.add(
                        FilmShelf.catalogue(
                                "search " + kind + " " + query,
                                name(kind),
                                IptvFilter.of(kind).search(query)));
        return result;
    }

    /** Runs in the background. */
    private Offer offer(
            IptvCatalog catalog,
            List<IptvSourceInfo> sources,
            List<FilmShelf> candidates,
            String query,
            boolean locked) {
        List<FilmShelf> result = new ArrayList<>();
        for (FilmShelf shelf : candidates) {
            IptvFilter filter = shelf.filter().withLocked(locked);
            if (!catalog.page(filter.sorted(IptvOrder.PROVIDER), 0, 1).isEmpty())
                result.add(FilmShelf.catalogue(shelf.key(), shelf.name(), filter));
        }
        List<IptvSourceInfo> enabled = new ArrayList<>(sources);
        enabled.removeIf(source -> !source.enabled());
        IptvSourceInfo failed = null;
        for (IptvSourceInfo source : enabled) {
            if (source.failure() != null && source.updated() == 0) failed = source;
            if (!query.isEmpty()) continue;
            for (IptvKind kind : KINDS)
                if (wants(kind)) groups(catalog, source, enabled.size() > 1, kind, locked, result);
        }
        return new Offer(result, failed, !enabled.isEmpty());
    }

    private static void groups(
            IptvCatalog catalog,
            IptvSourceInfo source,
            boolean several,
            IptvKind kind,
            boolean locked,
            List<FilmShelf> to) {
        IptvFilter groups =
                IptvFilter.groups(Group.Kind.valueOf(kind.name()))
                        .withLocked(locked)
                        .in(source.id());
        for (IptvEntry group : catalog.page(groups, 0, GROUPS))
            to.add(
                    FilmShelf.catalogue(
                            "group " + kind + " " + source.id() + " " + group.key(),
                            several ? group.name() + " · " + source.name() : group.name(),
                            IptvFilter.of(kind).group(group.id()).withLocked(locked)));
    }

    private void show(List<FilmShelf> own, Offer offer) {
        List<FilmShelf> every = new ArrayList<>(own);
        every.addAll(offer.shelves());
        shelves.show(every);
        String key = open != null ? open.key() : wanted;
        wanted = null;
        open(every.stream().filter(shelf -> shelf.key().equals(key)).findFirst().orElse(null));
        if (!every.isEmpty()) state.hide();
        else if (!query().isEmpty())
            state.show(R.drawable.ic_search, R.string.films_none_found, R.string.search_hint);
        else if (offer.failed() != null) {
            state.failed(
                    R.string.films_failed,
                    IptvTexts.reason(this, offer.failed().failure()),
                    R.string.iptv_sources,
                    this::sources);
        } else {
            state.show(
                    R.drawable.ic_film,
                    R.string.films_empty,
                    offer.any() ? R.string.films_empty_sources : R.string.films_empty_hint,
                    R.string.iptv_sources,
                    this::sources);
            state.also(R.string.films_to_library, () -> Navigation.open(this, Destination.LIBRARY));
        }
    }

    private void sources() {
        startActivity(new Intent(this, SourcesActivity.class));
    }

    /**
     * @param shelf shows everything in it; null leads back to all shelves
     */
    private void open(FilmShelf shelf) {
        boolean same = shelf == null ? open == null : shelf.equals(open);
        open = shelf;
        back.setVisibility(shelf == null ? View.GONE : View.VISIBLE);
        title.setText(shelf == null ? getString(R.string.films) : shelf.name());
        choices.setVisibility(shelf == null ? View.VISIBLE : View.GONE);
        list.setVisibility(shelf == null ? View.VISIBLE : View.GONE);
        all.setVisibility(shelf == null ? View.GONE : View.VISIBLE);
        if (same) return;
        grid.show(shelf);
        all.scrollToPosition(0);
        if (!all.isInTouchMode()) (shelf == null ? list : all).requestFocus();
    }

    private void toggleSearch() {
        boolean on = search.getVisibility() != View.VISIBLE;
        search.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) search.requestFocus();
        else {
            search.setText("");
            refresh();
        }
    }

    @Override
    boolean search() {
        search.setVisibility(View.VISIBLE);
        return search.requestFocus();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (open != null) open(null);
        else if (search.getVisibility() == View.VISIBLE) toggleSearch();
        else super.onBackPressed();
    }

    private final class Cards implements PosterCard.Actions {
        public void open(Titles.Title title) {
            WorkActivity.open(FilmsActivity.this, title);
        }

        public void hold(Titles.Title title) {
            new CorrectionDialog(FilmsActivity.this, title).menu();
        }

        public void open(IptvEntry entry) {
            if (entry.locked() && !iptv.parental.unlocked())
                iptv.parental.ask(
                        FilmsActivity.this,
                        () -> {
                            refresh();
                            open(entry);
                        });
            else startActivity(TitleActivity.intent(FilmsActivity.this, entry));
        }

        public void hold(IptvEntry entry) {
            menus.one(entry, IptvFilter.of(entry.kind()).search(entry.name()), null);
        }
    }
}
