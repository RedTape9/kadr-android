package dev.kadr;

import java.util.*;
import java.util.function.*;

/** What was watched when. Writes every change through to its store. Confined to one thread. */
public final class History implements Library.Listener {
    public interface Store {
        /** Inserts or replaces an entry by its id. */
        void saveEntry(Entry entry);

        void deleteEntry(long id);

        void clearHistory();
    }

    /**
     * @param name address of the video
     * @param started when it was opened, in milliseconds like all times
     * @param ended when it was last seen playing
     * @param watched how long it really ran
     */
    public record Entry(
            long id,
            String name,
            String title,
            long started,
            long ended,
            long position,
            long duration,
            boolean finished,
            long watched) {}

    /** A shorter break belongs to the same evening. */
    private static final long BREAK = 3 * 3_600_000L;

    /** Progress is reported every few seconds; a longer gap was a pause. */
    private static final long GAP = 20_000;

    private static final int MOST = 5000;
    private final Store store;
    private final LongSupplier clock;
    private final UnaryOperator<String> titles;
    private final TreeMap<Long, Entry> entries = new TreeMap<>();
    private final Map<String, Long> latest = new HashMap<>();

    /**
     * @param titles name of a video by its address
     */
    public History(Store store, LongSupplier clock, UnaryOperator<String> titles) {
        this.store = store;
        this.clock = clock;
        this.titles = titles;
    }

    public void load(List<Entry> saved) {
        for (Entry entry : saved) put(entry);
        trim();
    }

    private void put(Entry entry) {
        entries.put(entry.id(), entry);
        latest.merge(entry.name(), entry.id(), Math::max);
    }

    private void trim() {
        while (entries.size() > MOST) remove(entries.firstKey());
    }

    /** The newest first. */
    public List<Entry> entries() {
        return new ArrayList<>(entries.descendingMap().values());
    }

    /** The last time a video was watched, or null. */
    public Entry last(String name) {
        Long id = latest.get(name);
        return id == null ? null : entries.get(id);
    }

    public void remove(long id) {
        Entry entry = entries.remove(id);
        if (entry == null) return;
        latest.remove(entry.name());
        for (Entry other : entries.values())
            if (other.name().equals(entry.name())) latest.put(other.name(), other.id());
        store.deleteEntry(id);
    }

    public void clear() {
        entries.clear();
        latest.clear();
        store.clearHistory();
    }

    @Override
    public void progressed(String uri, long time, long length, boolean finished) {
        // Being set back to the start is no watching.
        if (time <= 0 && length > 0) return;
        long now = clock.getAsLong();
        Entry last = last(uri);
        boolean same = last != null && !last.finished() && now - last.ended() < BREAK && now >= last.ended();
        long id = entries.isEmpty() ? 1 : entries.lastKey() + 1;
        long gap = same ? now - last.ended() : 0;
        Entry entry =
                new Entry(
                        same ? last.id() : id,
                        uri,
                        titles.apply(uri),
                        same ? last.started() : now,
                        now,
                        time,
                        length,
                        finished,
                        same ? last.watched() + (gap <= GAP ? gap : 0) : 0);
        put(entry);
        store.saveEntry(entry);
        trim();
    }

    /** Time spent watching since then. */
    public long watched(long since) {
        long total = 0;
        for (Entry entry : entries.values()) if (entry.ended() >= since) total += entry.watched();
        return total;
    }

    @Override
    public void added(Collection<String> uris) {}

    @Override
    public void finished(String uri) {}

    /** What is taken out of the library leaves no trace. */
    @Override
    public void removed(String uri) {
        while (latest.containsKey(uri)) remove(latest.get(uri));
    }
}
