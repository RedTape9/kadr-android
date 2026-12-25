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

/** Channels, films and series of all TV sources. */
public final class LiveActivity extends Screen {
    private static final int WIDE = 600;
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
    private TextView title, group, empty;
    private View guide;
    private EditText search;
    private IptvFilter filter = IptvFilter.of(IptvKind.CHANNEL);
    private List<IptvEntry> moving;
    private IptvEntry shownGroup;
    private String groupName;
    private boolean wide, hidden, browsing, resumed;

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        iptv = app().iptv;
        menus = new EntryMenus(this, this::reload, this::move);
        wide = Navigation.contentWidth(this) >= WIDE;
        LinearLayout root = box(true);
        root.addView(header = header(), MATCH_PARENT, dp(56));
        root.addView(selection = selection(), MATCH_PARENT, dp(56));
        search = new EditText(this);
        search.setHint(R.string.iptv_search_hint);
        search.setSingleLine();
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
        root.addView(search, MATCH_PARENT, WRAP_CONTENT);
        root.addView(choices = choices(), MATCH_PARENT, WRAP_CONTENT);
        group = heading("", 15);
        single(group);
        group.setMinHeight(dp(48));
        group.setFocusable(true);
        group.setBackground(tile(PANEL, 14));
        pad(group, 16, 0);
        group.setOnClickListener(v -> browse(!browsing));
        LinearLayout bar = box(false);
        pad(bar, 14, 4);
        flex(bar, group);
        bar.setVisibility(wide ? View.GONE : View.VISIBLE);
        choices.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        root.addView(content(), new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        setContentView(Navigation.frame(this, Destination.LIVE, root));
        results = new SearchResults(this);
        body.addView(results.view);
        choose(0);
        resumed = state != null;
    }

    private LinearLayout header() {
        LinearLayout row = box(false);
        pad(row, 6, 4);
        row.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        title = heading(getString(R.string.iptv_live), 20);
        single(title);
        pad(title, 6, 0);
        flex(row, title);
        row.addView(guide = icon(R.drawable.ic_guide, R.string.guide_title, this::guide));
        row.addView(icon(R.drawable.ic_search, R.string.search, this::toggleSearch));
        row.addView(icon(R.drawable.ic_more, R.string.more, this::menu));
        return row;
    }

    private LinearLayout selection() {
        LinearLayout row = box(false);
        pad(row, 6, 4);
        row.setBackgroundColor(PANEL);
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
            tabs[i].setMinHeight(dp(46));
            tabs[i].setFocusable(true);
            tabs[i].setOnClickListener(v -> choose(index));
            flex(row, tabs[i]);
        }
        column.addView(row, MATCH_PARENT, WRAP_CONTENT);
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
        empty = text("", 15, MUTED);
        empty.setLineSpacing(dp(4), 1);
        empty.setFocusable(true);
        pad(empty, 26, 0);
        body = new FrameLayout(this);
        body.addView(entries.view);
        body.addView(empty, MATCH_PARENT, MATCH_PARENT);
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
            tabs[i].setBackground(tile(i == tab ? PANEL : INK, 15));
            tabs[i].setTextColor(i == tab ? MINT : MUTED);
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
                () ->
                        groups.current(
                                filter.withHidden(false)
                                        .withLocked(false)
                                        .sorted(IptvOrder.PROVIDER)));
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
        title.setText(moving == null ? R.string.iptv_live : R.string.iptv_move_hint);
        title.setTextSize(moving == null ? 20 : 14);
        title.setSingleLine(moving == null);
        // Leaves room for the longer text.
        guide.setVisibility(moving == null ? View.VISIBLE : View.GONE);
        title.setMaxLines(moving == null ? 1 : 3);
        choices.setVisibility(searching ? View.GONE : View.VISIBLE);
        entries.view.setVisibility(browsing || searching ? View.GONE : View.VISIBLE);
        if (results != null) results.view.setVisibility(searching ? View.VISIBLE : View.GONE);
        boolean nothing = entries.nothing() && !browsing && !searching;
        empty.setVisibility(nothing ? View.VISIBLE : View.GONE);
        if (nothing) explain();
    }

    /** Without any source this is where everybody starts. */
    private void explain() {
        iptv.sources(
                sources -> {
                    boolean none = sources.isEmpty();
                    empty.setText(
                            none
                                    ? R.string.iptv_start_hint
                                    : filter.favorites()
                                            ? R.string.iptv_favorites_hint
                                            : R.string.iptv_nothing);
                    empty.setTextColor(none ? MINT : MUTED);
                    empty.setOnClickListener(none ? v -> manage() : null);
                    empty.setClickable(none);
                });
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
                .setTitle(R.string.iptv_live)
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
        if (!resumed && app().settings.get(IptvPreferences.RESUME)) resumeLast();
        resumed = true;
    }

    private void resumeLast() {
        IptvFilter watched = IptvFilter.of(IptvKind.CHANNEL).watched();
        iptv.read(
                catalog -> {
                    List<IptvEntry> last = catalog.page(watched, 0, 1);
                    if (last.isEmpty()) return null;
                    IptvFilter all = IptvFilter.of(IptvKind.CHANNEL);
                    return new LiveRequest(all, catalog.place(all, last.get(0)), last.get(0));
                },
                null,
                last -> {
                    if (last != null && !isDestroyed()) LiveLayer.open(this, last);
                });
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
