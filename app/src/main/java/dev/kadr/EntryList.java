package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Programme;

import java.util.*;

/**
 * A list of any length. Only pages around the visible part are read, so 50,000 channels take no
 * more memory than 500. A ListView is enough for this: rows are reused, and it brings focus
 * handling for remote controls and a fast scroller without another library.
 */
final class EntryList extends BaseAdapter {
    interface Listener {
        void open(IptvFilter filter, int index, IptvEntry entry);

        /** Long press or menu key. */
        void menu(IptvEntry entry);

        /** The number of entries is known, or the selection has changed. */
        void changed();
    }

    private static final int PAGE = 60;
    private static final int PAGES = 12;
    private static final int UNKNOWN = -1;
    private final Screen screen;
    private final Iptv iptv;
    private final Logos logos;
    private final Listener listener;
    final ListView view;
    private final Map<Integer, List<IptvEntry>> pages =
            new LinkedHashMap<>(16, .75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, List<IptvEntry>> eldest) {
                    return size() > PAGES;
                }
            };
    private final Set<Integer> loading = new HashSet<>();
    private final Map<String, Programme> running = new HashMap<>();
    private final Map<String, IptvEntry> selected = new LinkedHashMap<>();
    private IptvFilter filter;
    private int count = UNKNOWN;
    private int generation;
    private int start = -1;
    private String playing = "";
    private volatile int first, last;

    EntryList(Screen screen, Listener listener) {
        this.screen = screen;
        this.listener = listener;
        iptv = screen.app().iptv;
        logos = screen.app().logos;
        view = new ListView(screen);
        view.setDivider(null);
        view.setFastScrollEnabled(true);
        view.setAdapter(this);
        view.setOnItemClickListener((parent, row, index, id) -> click(index));
        view.setOnItemLongClickListener(
                (parent, row, index, id) -> {
                    IptvEntry entry = entry(index);
                    if (entry != null) listener.menu(entry);
                    return true;
                });
        view.setOnScrollListener(
                new AbsListView.OnScrollListener() {
                    public void onScrollStateChanged(AbsListView list, int state) {}

                    public void onScroll(AbsListView list, int from, int visible, int total) {
                        first = from;
                        last = from + visible;
                    }
                });
    }

    private void click(int index) {
        IptvEntry entry = entry(index);
        if (entry == null) return;
        if (selected.isEmpty()) listener.open(filter, index, entry);
        else select(entry);
    }

    IptvFilter filter() {
        return filter;
    }

    /** Shows another list. */
    void show(IptvFilter filter, int from) {
        this.filter = filter;
        count = UNKNOWN;
        selected.clear();
        start = from;
        refresh();
    }

    /** Reads everything again and stays where it is. */
    void refresh() {
        if (filter == null) return;
        int current = ++generation;
        loading.clear();
        running.clear();
        IptvFilter wanted = filter;
        iptv.read(
                catalog -> catalog.count(wanted),
                0,
                found -> {
                    if (current != generation) return;
                    count = found;
                    pages.clear();
                    notifyDataSetChanged();
                    if (start >= 0) view.setSelection(start);
                    start = -1;
                    listener.changed();
                });
    }

    /** Whether there is nothing to show; false while that is not known yet. */
    boolean nothing() {
        return count == 0;
    }

    int size() {
        return Math.max(0, count);
    }

    /** Marks the entry that is on. */
    void playing(LiveRequest request) {
        String name = request == null ? "" : id(request.entry());
        if (name.equals(playing)) return;
        playing = name;
        notifyDataSetChanged();
    }

    private static String id(IptvEntry entry) {
        return entry.source() + "/" + entry.key();
    }

    void select(IptvEntry entry) {
        if (selected.remove(id(entry)) == null) selected.put(id(entry), entry);
        notifyDataSetChanged();
        listener.changed();
    }

    void selectAll() {
        IptvFilter wanted = filter;
        int total = size();
        iptv.read(
                catalog -> catalog.page(wanted, 0, total),
                List.<IptvEntry>of(),
                all -> {
                    if (wanted != filter) return;
                    for (IptvEntry entry : all) selected.put(id(entry), entry);
                    notifyDataSetChanged();
                    listener.changed();
                });
    }

    void selectNone() {
        selected.clear();
        notifyDataSetChanged();
        listener.changed();
    }

    /** In the order in which they were selected. */
    List<IptvEntry> selected() {
        return new ArrayList<>(selected.values());
    }

    /** Null while the page is still being read. */
    IptvEntry entry(int index) {
        List<IptvEntry> page = pages.get(index / PAGE);
        if (page == null) load(index / PAGE);
        return page == null || index % PAGE >= page.size() ? null : page.get(index % PAGE);
    }

    private void load(int page) {
        if (!loading.add(page)) return;
        int current = generation;
        IptvFilter wanted = filter;
        long now = System.currentTimeMillis();
        iptv.read(
                catalog -> near(page) ? catalog.page(wanted, page * PAGE, PAGE) : null,
                null,
                found -> {
                    if (current != generation) return;
                    loading.remove(page);
                    if (found == null) return;
                    pages.put(page, found);
                    notifyDataSetChanged();
                    if (wanted.kind() == IptvKind.CHANNEL) programmes(found, now);
                });
    }

    /** After a quick scroll nobody needs the pages in between any more. */
    private boolean near(int page) {
        return page >= first / PAGE - 1 && page <= last / PAGE + 1;
    }

    private void programmes(List<IptvEntry> page, long now) {
        int current = generation;
        iptv.<Map<IptvEntry, List<Programme>>>guides(
                guides -> guides.programmes(page, now, now + 1),
                Map.of(),
                found -> {
                    if (current != generation || found.isEmpty()) return;
                    found.forEach((entry, list) -> running.put(id(entry), list.get(0)));
                    notifyDataSetChanged();
                });
    }

    /** Call about once a minute, so that the programmes move on. */
    void tick() {
        long now = System.currentTimeMillis();
        for (int page = first / PAGE; page <= last / PAGE; page++) {
            List<IptvEntry> entries = pages.get(page);
            if (entries != null && filter.kind() == IptvKind.CHANNEL) programmes(entries, now);
        }
    }

    public int getCount() {
        return size();
    }

    public Object getItem(int index) {
        return entry(index);
    }

    public long getItemId(int index) {
        return index;
    }

    public View getView(int index, View reused, ViewGroup parent) {
        EntryRow row =
                reused != null && reused.getTag() instanceof EntryRow known
                        ? known
                        : new EntryRow(screen, logos);
        IptvEntry entry = entry(index);
        if (entry == null) row.clear();
        else {
            String id = id(entry);
            row.show(
                    entry, running.get(id), id.equals(playing), !selected.isEmpty(), selected.containsKey(id));
        }
        return row.view;
    }
}
