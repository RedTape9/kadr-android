package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.*;

import java.util.*;

/** The channels of all TV sources, or the lists and groups of their films and series. */
public final class LiveActivity extends Screen {
    private static final int WIDE = 600;
    private static final String FILMS = "films";
    private static final String TAB = "tab", GROUP = "group", QUERY = "query";
    private static final long MINUTE = 60_000;
    private static final long TYPING = 250;
    private static final IptvKind[] KINDS = {IptvKind.CHANNEL, IptvKind.MOVIE, IptvKind.SERIES};
    private static final int[] TABS = {
        R.string.iptv_channels_tab, R.string.iptv_movies_tab, R.string.iptv_series_tab
    };
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TextView[] tabs = new TextView[TABS.length];
    private Iptv iptv;
    private EntryMenus menus;
    private EntryList entries;
    private GroupList groups;
    private SearchResults results;
    private LinearLayout header, selection, choices;
    private FrameLayout body;
    private TextView title, group;
    private StateView state;
    private View guide;
    private EditText search;
    private IptvFilter filter = IptvFilter.of(IptvKind.CHANNEL);
    /** As it is in the list of groups. */
    private IptvFilter shown = filter;
    private List<IptvEntry> moving;
    private IptvEntry shownGroup;
    private String groupName;
    private boolean wide, hidden, browsing, resumed, films;
    /** Key of the group that was shown before the screen was built again. */
    private String before;

    /** All films and series with their groups, to look something up or to put it in order. */
    static Intent films(Screen screen) {
        return new Intent(screen, LiveActivity.class).putExtra(FILMS, true);
    }

    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        iptv = app().iptv;
        films = getIntent().getBooleanExtra(FILMS, false);
        menus = new EntryMenus(this, this::reload, this::move);
        wide = Navigation.contentWidth(this) >= WIDE;
        LinearLayout root = box(true);
        root.addView(header = header(), MATCH_PARENT, WRAP_CONTENT);
        root.addView(selection = selection(), MATCH_PARENT, WRAP_CONTENT);
        search = new EditText(this);
        search.setHint(R.string.iptv_search_hint);
        search.setSingleLine();
        search.setId(R.id.live_search);
        search.setVisibility(View.GONE);
        pad(search, 20, 12);
        search.addTextChangedListener(
                new TextWatcher() {
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    public void onTextChanged(CharSequence s, int a, int b, int c) {}

                    public void afterTextChanged(Editable s) {
                        handler.removeCallbacks(find);
                        handler.postDelayed(find, TYPING);
                    }
                });
        root.addView(new VoiceField(this, search), MATCH_PARENT, WRAP_CONTENT);
        root.addView(choices = choices(), MATCH_PARENT, WRAP_CONTENT);
        group = heading("", 15);
        single(group);
        group.setMinHeight(dp(48));
        group.setFocusable(true);
        group.setBackground(tile(palette.surface(), 12));
        pad(group, 16, 0);
        group.setOnClickListener(v -> browse(!browsing));
        LinearLayout bar = box(false);
        pad(bar, 14, 4);
        flex(bar, group);
        bar.setVisibility(wide ? View.GONE : View.VISIBLE);
        choices.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        root.addView(content(), new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        setContentView(
                Navigation.frame(
                        this, films ? Destination.FILMS : Destination.LIVE, root));
        results = new SearchResults(this);
        body.addView(results.view);
        before = saved == null ? null : saved.getString(GROUP);
        choose(saved == null ? films ? 1 : 0 : saved.getInt(TAB));
        String query = saved == null ? null : saved.getString(QUERY);
        if (query != null) {
            search.setVisibility(View.VISIBLE);
            search.setText(query);
        }
        resumed = saved != null;
    }

    protected void onSaveInstanceState(Bundle saved) {
        super.onSaveInstanceState(saved);
        saved.putInt(TAB, Arrays.asList(KINDS).indexOf(filter.kind()));
        saved.putString(GROUP, groups.key(shown));
        if (search.getVisibility() == View.VISIBLE)
            saved.putString(QUERY, search.getText().toString());
    }

    private LinearLayout header() {
        LinearLayout row = box(false);
        pad(row, 6, 4);
        // Live TV is one of the main areas, the lists of films belong to another one.
        if (films) row.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        title = heading(getString(name()), 24);
        single(title);
        pad(title, films ? 6 : 12, 0);
        title.setMinHeight(dp(56));
        flex(row, title);
        row.addView(guide = icon(R.drawable.ic_guide, R.string.guide_title, this::guide));
        row.addView(icon(R.drawable.ic_search, R.string.search, this::toggleSearch));
        row.addView(icon(R.drawable.ic_more, R.string.more, this::menu));
        return row;
    }

    private int name() {
        return films ? R.string.films : R.string.iptv_live;
    }

    private LinearLayout selection() {
        LinearLayout row = box(false);
        pad(row, 6, 4);
        row.setBackgroundColor(palette.surface());
        row.addView(icon(R.drawable.ic_close, R.string.cancel, this::stopSelecting));
        TextView count = heading("", 16);
        single(count);
        pad(count, 6, 0);
        flex(row, count);
        row.addView(icon(R.drawable.ic_check, R.string.iptv_select_all, () -> entries.selectAll()));
        row.addView(
                icon(
                        R.drawable.ic_more,
                        R.string.iptv_actions,
                        () ->
                                menus.many(
                                        entries.selected(), filter, () -> entries.selectNone())));
        row.setTag(count);
        row.setVisibility(View.GONE);
        return row;
    }

    private LinearLayout choices() {
        LinearLayout column = box(true);
        LinearLayout row = box(false);
        pad(row, 14, 4);
        for (int i = 0; i < TABS.length; i++) {
            int index = i;
            tabs[i] = heading(getString(TABS[i]), 15);
            tabs[i].setMinHeight(dp(48));
            tabs[i].setFocusable(true);
            tabs[i].setOnClickListener(v -> choose(index));
            // Channels and films are separate areas.
            tabs[i].setVisibility((KINDS[i] != IptvKind.CHANNEL) == films ? View.VISIBLE : View.GONE);
            flex(row, tabs[i]);
        }
        if (films) column.addView(row, MATCH_PARENT, WRAP_CONTENT);
        return column;
    }

    private View content() {
        entries =
                new EntryList(
                        this,
                        new EntryList.Listener() {
                            public void open(IptvFilter filter, int index, IptvEntry entry) {
                                if (moving != null) place(entry);
                                else LiveActivity.this.open(filter, index, entry);
                            }

                            public void menu(IptvEntry entry) {
                                if (moving != null) return;
                                if (!entries.selected().isEmpty()) entries.select(entry);
                                else menus.one(entry, filter, () -> entries.select(entry));
                            }

                            public void changed() {
                                showState();
                            }
                        });
        groups = new GroupList(this, this::show, this::groupMenu);
        entries.view.setId(R.id.live_list);
        groups.view.setId(R.id.live_groups);
        state = new StateView(this);
        body = new FrameLayout(this);
        body.addView(entries.view);
        body.addView(state, MATCH_PARENT, MATCH_PARENT);
        if (!wide) {
            body.addView(groups.view);
            return body;
        }
        LinearLayout both = box(false);
        both.addView(groups.view, dp(230), MATCH_PARENT);
        both.addView(body, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        return both;
    }

    private void choose(int tab) {
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setBackground(tile(i == tab ? palette.surface() : palette.background(), 12));
            tabs[i].setTextColor(i == tab ? palette.accent() : palette.muted());
            tabs[i].setSelected(i == tab);
        }
        shownGroup = null;
        show(IptvFilter.of(KINDS[tab]), getString(R.string.iptv_all));
        loadGroups();
    }

    private void loadGroups() {
        groups.load(
                filter.kind(),
                hidden,
                iptv.parental.listed(),
                () -> {
                    groups.current(shown);
                    GroupList.Row row = groups.row(before);
                    before = null;
                    if (row != null) show(row);
                });
    }

    private IptvOrder order(IptvKind kind) {
        return kind == IptvKind.CHANNEL
                ? IptvOrder.PROVIDER
                : app().settings.get(IptvPreferences.ORDER);
    }

    private void sort() {
        IptvOrder[] orders = IptvOrder.values();
        String[] labels = new String[orders.length];
        for (int i = 0; i < labels.length; i++) labels[i] = IptvOrder.name(this, orders[i]);
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.film_order)
                .setSingleChoiceItems(
                        labels,
                        app().settings.get(IptvPreferences.ORDER).ordinal(),
                        (dialog, index) -> {
                            dialog.dismiss();
                            app().settings.set(IptvPreferences.ORDER, orders[index]);
                            filter = filter.sorted(order(filter.kind()));
                            entries.show(filter, 0);
                        })
                .show();
    }

    /** Another profile is active, or the PIN was entered. */
    void refreshLocks() {
        filter = filter.withLocked(iptv.parental.listed());
        reload();
    }

    private void show(GroupList.Row row) {
        IptvEntry group = row.group();
        if (group != null && group.locked() && !iptv.parental.unlocked()) {
            iptv.parental.ask(
                    this,
                    () -> {
                        refreshLocks();
                        show(row);
                    });
            return;
        }
        shownGroup = row.group();
        show(row.filter(), row.title());
    }

    private void show(IptvFilter wanted, String name) {
        moving = null;
        shown = wanted;
        filter =
                wanted.withHidden(hidden)
                        .withLocked(iptv.parental.listed())
                        .sorted(order(wanted.kind()));
        groupName = name;
        group.setText(getString(R.string.iptv_group_current, name));
        groups.current(wanted);
        browse(false);
        entries.show(filter, 0);
    }

    /** Swaps channels and groups where there is no room for both. */
    private void browse(boolean on) {
        browsing = on && !wide;
        if (!wide) groups.view.setVisibility(browsing ? View.VISIBLE : View.GONE);
        showState();
        if (browsing) groups.view.requestFocus();
    }

    private void groupMenu(GroupList.Row row) {
        if (row.list() != null) menus.group(row.list());
        else if (row.group() != null) menus.one(row.group(), groupFilter(), () -> {});
    }

    private IptvFilter groupFilter() {
        return IptvFilter.groups(Group.Kind.valueOf(filter.kind().name()));
    }

    private void showState() {
        int count = entries.selected().size();
        boolean searching = searching();
        selection.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        header.setVisibility(count > 0 ? View.GONE : View.VISIBLE);
        if (count > 0)
            ((TextView) selection.getTag())
                    .setText(
                            getResources()
                                    .getQuantityString(R.plurals.iptv_selected, count, count));
        title.setText(moving == null ? name() : R.string.iptv_move_hint);
        title.setTextSize(moving != null ? 14 : films ? 17 : 24);
        // The name of the films needs two lines in some languages.
        boolean one = moving == null && !large() && !films;
        title.setSingleLine(one);
        title.setMaxLines(one ? 1 : 4);
        // Leaves room for the longer text.
        guide.setVisibility(moving == null ? View.VISIBLE : View.GONE);
        choices.setVisibility(searching ? View.GONE : View.VISIBLE);
        entries.view.setVisibility(browsing || searching ? View.GONE : View.VISIBLE);
        if (results != null) results.view.setVisibility(searching ? View.VISIBLE : View.GONE);
        if (browsing || searching || entries.size() > 0) state.hide();
        else if (entries.nothing()) explain();
        else state.loading();
    }

    /** Without any source this is where everybody starts. */
    private void explain() {
        iptv.sources(
                sources -> {
                    if (!entries.nothing() || browsing || searching()) return;
                    int icon = films ? R.drawable.ic_film : R.drawable.ic_tv;
                    IptvSourceInfo failed = null;
                    for (IptvSourceInfo source : sources)
                        if (source.failure() != null && source.updated() == 0) failed = source;
                    if (sources.isEmpty())
                        state.show(
                                icon,
                                R.string.live_empty,
                                R.string.iptv_start_hint,
                                R.string.iptv_source_add,
                                this::manage);
                    else if (filter.favorites())
                        state.show(
                                R.drawable.ic_heart,
                                R.string.live_no_favorites,
                                R.string.iptv_favorites_hint,
                                R.string.live_show_all,
                                () -> everything());
                    else if (failed != null)
                        state.failed(
                                R.string.live_failed,
                                IptvTexts.reason(this, failed.failure()),
                                R.string.iptv_sources,
                                this::manage);
                    else if (!shown.equals(IptvFilter.of(filter.kind())))
                        state.show(
                                icon,
                                R.string.live_nothing,
                                R.string.live_nothing_hint,
                                R.string.live_show_all,
                                () -> everything());
                    else
                        state.show(
                                icon,
                                R.string.live_nothing,
                                R.string.live_update_hint,
                                R.string.iptv_sources,
                                this::manage);
                });
    }

    private void everything() {
        shownGroup = null;
        show(IptvFilter.of(filter.kind()), getString(R.string.iptv_all));
    }

    private void manage() {
        startActivity(new Intent(this, SourcesActivity.class));
    }

    private void open(IptvFilter from, int index, IptvEntry entry) {
        if (entry.locked() && !iptv.parental.unlocked()) {
            iptv.parental.ask(
                    this,
                    () -> {
                        refreshLocks();
                        open(from, index, entry);
                    });
            return;
        }
        if (entry.kind() == IptvKind.CHANNEL)
            LiveLayer.open(this, new LiveRequest(from, index, entry));
        else startActivity(TitleActivity.intent(this, entry));
    }

    void openFound(IptvEntry entry) {
        open(IptvFilter.of(entry.kind()).in(entry.source()), 0, entry);
    }

    private void move(List<IptvEntry> chosen) {
        entries.selectNone();
        moving = chosen;
        showState();
    }

    private void place(IptvEntry before) {
        List<IptvEntry> chosen = moving;
        moving = null;
        showState();
        for (IptvEntry entry : chosen)
            if (filter.list() == 0 && entry.source() != before.source()) {
                toast(R.string.iptv_move_source);
                return;
            }
        if (chosen.contains(before)) return;
        if (filter.list() != 0)
            iptv.lists(
                    lists -> {
                        lists.place(filter.list(), chosen, before);
                        return true;
                    },
                    false,
                    done -> reload());
        else iptv.change(custom -> custom.place(chosen, before), this::reload);
    }

    private void reload() {
        if (isDestroyed()) return;
        IptvEntry known = shownGroup;
        if (known == null) {
            loadGroups();
            entries.refresh();
            return;
        }
        // Ids change with every update, so the group has to be looked up again.
        iptv.read(
                catalog -> catalog.find(IptvKind.GROUP, known.source(), known.key()),
                null,
                now -> {
                    if (known != shownGroup) return;
                    shownGroup = now == null ? known : now;
                    filter = filter.group(shownGroup.id());
                    loadGroups();
                    if (shownGroup.id() == known.id()) entries.refresh();
                    else entries.show(filter, 0);
                });
    }

    private void menu() {
        String[] labels = {
            getString(R.string.iptv_sources),
            getString(hidden ? R.string.iptv_hidden_off : R.string.iptv_hidden_on),
            getString(R.string.iptv_recent_clear),
            getString(R.string.film_order),
            getString(R.string.remind_title),
            getString(R.string.record_title),
            getString(R.string.profiles),
            getString(R.string.multi_title),
            getString(R.string.settings)
        };
        new android.app.AlertDialog.Builder(this)
                .setTitle(name())
                .setItems(
                        labels,
                        (dialog, index) -> {
                            switch (index) {
                                case 0 -> manage();
                                case 1 -> {
                                    hidden = !hidden;
                                    filter = filter.withHidden(hidden);
                                    entries.show(filter, 0);
                                    loadGroups();
                                }
                                case 2 ->
                                        iptv.lists(
                                                lists -> {
                                                    lists.forgetWatched();
                                                    return true;
                                                },
                                                false,
                                                done -> reload());
                                case 3 -> sort();
                                case 4 ->
                                        startActivity(new Intent(this, RemindersActivity.class));
                                case 5 ->
                                        startActivity(new Intent(this, RecordingsActivity.class));
                                case 6 ->
                                        startActivity(new Intent(this, ProfilesActivity.class));
                                case 7 -> MultiActivity.open(this, List.of());
                                default ->
                                        startActivity(new Intent(this, SettingsActivity.class));
                            }
                        })
                .show();
    }

    /** Shows the same channels as this list, if it is one of channels. */
    private void guide() {
        boolean channels = filter.kind() == IptvKind.CHANNEL;
        GuideActivity.open(
                this,
                channels ? filter.withLocked(false) : IptvFilter.of(IptvKind.CHANNEL),
                channels ? groupName : getString(R.string.iptv_all));
    }

    private void toggleSearch() {
        boolean on = search.getVisibility() != View.VISIBLE;
        search.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) search.requestFocus();
        else search.setText("");
        showState();
    }

    @Override
    boolean search() {
        search.setVisibility(View.VISIBLE);
        search.requestFocus();
        return true;
    }

    @Override
    public boolean onKeyDown(int key, KeyEvent event) {
        if (app().bindings.command(key) != Command.GUIDE) return super.onKeyDown(key, event);
        guide();
        return true;
    }

    private boolean searching() {
        return search != null && search.getText().toString().trim().length() > 0;
    }

    private final Runnable find =
            () -> {
                if (searching()) results.find(search.getText().toString());
                showState();
            };

    private void stopSelecting() {
        entries.selectNone();
    }

    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (moving != null) {
            moving = null;
            showState();
        } else if (!entries.selected().isEmpty()) stopSelecting();
        else if (browsing) browse(false);
        else if (search.getVisibility() == View.VISIBLE) toggleSearch();
        else super.onBackPressed();
    }

    protected void onStart() {
        super.onStart();
        // The app was left, or another profile was chosen.
        iptv.parental.load(this::refreshLocks);
        // The system may have dropped the alarm, for example after a forced stop.
        app().planner.check(() -> {});
        handler.postDelayed(minute, MINUTE);
        if (!resumed && app().settings.get(IptvPreferences.RESUME)) LastChannel.open(this);
        resumed = true;
    }

    protected void onStop() {
        handler.removeCallbacks(minute);
        super.onStop();
    }

    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private final Runnable minute =
            new Runnable() {
                public void run() {
                    entries.tick();
                    handler.postDelayed(this, MINUTE);
                }
            };
}
