package dev.kadr;

import dev.kadr.iptv.*;

import java.util.*;

/**
 * Channels and their programmes for a guide of any size. Only what is visible is read: a few
 * channels at a time, and of those half a day at a time.
 */
final class GuideData {
    static final int PAGE = 20;
    static final long BLOCK = 12 * 3_600_000L;
    private static final int PAGES = 20;
    private static final int BLOCKS = 60;

    private record Part(int page, long block) {}

    private final Iptv iptv;
    private final Runnable changed;
    private final Map<Integer, List<IptvEntry>> pages = recent(PAGES);
    private final Map<Part, Map<Long, List<Programme>>> parts = recent(BLOCKS);
    private final Set<Object> loading = new HashSet<>();
    private IptvFilter filter;
    private int count = -1;
    private int generation;

    /**
     * @param changed there is something else to draw
     */
    GuideData(Iptv iptv, Runnable changed) {
        this.iptv = iptv;
        this.changed = changed;
    }

    private static <K, V> Map<K, V> recent(int most) {
        return new LinkedHashMap<>(16, .75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > most;
            }
        };
    }

    void show(IptvFilter filter) {
        this.filter = filter;
        count = -1;
        refresh();
    }

    void refresh() {
        int current = ++generation;
        IptvFilter wanted = filter;
        iptv.read(
                catalog -> catalog.count(wanted),
                0,
                found -> {
                    if (current != generation) return;
                    pages.clear();
                    parts.clear();
                    loading.clear();
                    count = found;
                    changed.run();
                });
    }

    IptvFilter filter() {
        return filter;
    }

    /** Whether it is known that there is no channel. */
    boolean nothing() {
        return count == 0;
    }

    int size() {
        return Math.max(0, count);
    }

    /** Null while it is still being read. */
    IptvEntry channel(int row) {
        List<IptvEntry> page = pages.get(row / PAGE);
        if (page != null) return row % PAGE < page.size() ? page.get(row % PAGE) : null;
        int number = row / PAGE;
        if (row >= size() || !loading.add(number)) return null;
        int current = generation;
        IptvFilter wanted = filter;
        iptv.read(
                catalog -> catalog.page(wanted, number * PAGE, PAGE),
                List.<IptvEntry>of(),
                found -> {
                    if (current != generation) return;
                    loading.remove(number);
                    pages.put(number, found);
                    changed.run();
                });
        return null;
    }

    /** The part of a channel's programme around a period, or null while it is being read. */
    List<Slot> slots(int row, long from, long to) {
        IptvEntry channel = channel(row);
        if (channel == null) return null;
        long first = Math.floorDiv(from, BLOCK);
        long last = Math.floorDiv(to - 1, BLOCK);
        boolean complete = true;
        // A programme that lasts across midnight is part of both blocks.
        TreeMap<Long, Programme> found = new TreeMap<>();
        for (long block = first; block <= last; block++) {
            Map<Long, List<Programme>> part = part(row / PAGE, block);
            if (part == null) complete = false;
            else
                for (Programme each : part.getOrDefault(channel.id(), List.of()))
                    found.put(each.start(), each);
        }
        return complete
                ? Timeline.slots(List.copyOf(found.values()), first * BLOCK, (last + 1) * BLOCK)
                : null;
    }

    private Map<Long, List<Programme>> part(int page, long block) {
        Part wanted = new Part(page, block);
        Map<Long, List<Programme>> known = parts.get(wanted);
        if (known != null || !loading.add(wanted)) return known;
        int current = generation;
        List<IptvEntry> channels = pages.get(page);
        iptv.<Map<IptvEntry, List<Programme>>>guides(
                guides -> guides.programmes(channels, block * BLOCK, (block + 1) * BLOCK),
                Map.of(),
                found -> {
                    if (current != generation) return;
                    loading.remove(wanted);
                    Map<Long, List<Programme>> byId = new HashMap<>();
                    found.forEach((channel, programmes) -> byId.put(channel.id(), programmes));
                    parts.put(wanted, byId);
                    changed.run();
                });
        return null;
    }
}
