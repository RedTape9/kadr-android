package dev.kadr;

import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Group;

import java.util.*;
import java.util.function.Consumer;

/** Favourites, own groups and the groups of the sources. */
final class GroupList extends BaseAdapter {
    /**
     * @param group of a source, or null
     * @param list one of the user's own groups, or null
     */
    record Row(String title, IptvFilter filter, IptvEntry group, IptvList list) {}

    private static final int MOST = 5000;
    private final Screen screen;
    private final Iptv iptv;
    final ListView view;
    private List<Row> rows = List.of();
    private IptvFilter current;
    private int generation;

    GroupList(Screen screen, Consumer<Row> open, Consumer<Row> menu) {
        this.screen = screen;
        iptv = screen.app().iptv;
        view = new ListView(screen);
        view.setDivider(null);
        view.setAdapter(this);
        view.setFastScrollEnabled(true);
        view.setOnItemClickListener((parent, row, index, id) -> open.accept(rows.get(index)));
        view.setOnItemLongClickListener(
                (parent, row, index, id) -> {
                    menu.accept(rows.get(index));
                    return true;
                });
    }

    /**
     * @param hidden also groups the user has hidden
     * @param locked also groups that are locked for the active profile
     * @param done once the groups are shown
     */
    void load(IptvKind kind, boolean hidden, boolean locked, Runnable done) {
        int wanted = ++generation;
        IptvFilter all = IptvFilter.of(kind);
        IptvFilter groups =
                IptvFilter.groups(Group.Kind.valueOf(kind.name())).withLocked(locked);
        List<Row> found = new ArrayList<>();
        found.add(row(R.string.iptv_all, all));
        found.add(row(R.string.favorites, all.onlyFavorites()));
        found.add(row(R.string.iptv_recent, all.watched()));
        if (kind != IptvKind.CHANNEL) {
            found.add(row(R.string.film_continue, all.shelf(IptvShelf.CONTINUE)));
            found.add(row(R.string.film_watchlist, all.shelf(IptvShelf.WATCHLIST)));
        }
        iptv.<List<IptvList>>lists(
                IptvLists::list,
                List.of(),
                lists -> {
                    for (IptvList list : lists)
                        found.add(new Row(list.name(), all.list(list.id()), null, list));
                });
        iptv.sources(
                sources -> {
                    List<IptvSourceInfo> enabled = new ArrayList<>();
                    for (IptvSourceInfo source : sources) if (source.enabled()) enabled.add(source);
                    for (IptvSourceInfo source : enabled)
                        group(wanted, found, source, enabled.size() > 1, groups, all, hidden);
                    // Runs after all of the above, because reads keep their order.
                    iptv.read(
                            catalog -> true,
                            true,
                            unused -> {
                                if (wanted != generation) return;
                                rows = found;
                                notifyDataSetChanged();
                                done.run();
                            });
                });
    }

    private void group(
            int wanted,
            List<Row> to,
            IptvSourceInfo source,
            boolean several,
            IptvFilter groups,
            IptvFilter all,
            boolean hidden) {
        IptvFilter in = hidden ? groups.in(source.id()).withHidden() : groups.in(source.id());
        iptv.read(
                catalog -> catalog.page(in, 0, MOST),
                List.<IptvEntry>of(),
                found -> {
                    if (wanted != generation) return;
                    if (several)
                        to.add(new Row(source.name(), all.in(source.id()), null, null));
                    for (IptvEntry group : found)
                        to.add(new Row(group.name(), all.group(group.id()), group, null));
                });
    }

    private Row row(int title, IptvFilter filter) {
        return new Row(screen.getString(title), filter, null, null);
    }

    /** Marks the list that is shown. */
    void current(IptvFilter filter) {
        current = filter;
        notifyDataSetChanged();
    }

    /** The group that was hidden or renamed while the list stayed the same, or null. */
    Row find(IptvFilter filter) {
        for (Row row : rows) if (row.filter().equals(filter)) return row;
        return null;
    }

    /** Names a row in a way that outlives updates and new screens; null if there is none. */
    String key(IptvFilter filter) {
        Row row = find(filter);
        return row == null ? null : key(row);
    }

    private static String key(Row row) {
        return row.group() != null
                ? "group " + row.filter().source() + " " + row.group().source() + " " + row.group().key()
                : row.filter().toString();
    }

    /** Null if there is no such row, or no longer. */
    Row row(String key) {
        for (Row row : rows) if (key(row).equals(key)) return row;
        return null;
    }

    public int getCount() {
        return rows.size();
    }

    public Row getItem(int index) {
        return rows.get(index);
    }

    public long getItemId(int index) {
        return index;
    }

    public View getView(int index, View reused, ViewGroup parent) {
        TextView view =
                reused instanceof TextView known ? known : screen.heading("", 15);
        Row row = rows.get(index);
        boolean source = row.group() == null && row.filter().source() != 0;
        boolean locked = row.group() != null && row.group().locked();
        view.setText(row.title());
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(
                0, 0, locked ? R.drawable.ic_lock : 0, 0);
        view.setContentDescription(
                locked ? row.title() + ", " + screen.getString(R.string.profile_locked) : null);
        screen.single(view);
        view.setMinHeight(screen.dp(48));
        view.setPaddingRelative(screen.dp(row.group() == null ? 16 : 24), 0, screen.dp(12), 0);
        Spoken.current(view, row.filter().equals(current));
        view.setBackground(
                row.filter().equals(current)
                        ? screen.tile(screen.palette.surface(), 12)
                        : null);
        boolean hidden = row.group() != null && row.group().hidden();
        view.setTextColor(
                row.filter().equals(current)
                        ? screen.palette.accent()
                        : hidden || source ? screen.palette.muted() : screen.palette.text());
        return view;
    }
}
