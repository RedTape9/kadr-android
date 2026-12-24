package dev.kadr;

import java.util.*;

/** Where intro and credits are, per series. Confined to one thread. */
public final class SeriesMarks {
    public static final Marks NONE = new Marks(-1, -1, -1);

    /**
     * Times in milliseconds, -1 if not set.
     *
     * @param credits counted from the end, because episodes differ in length
     */
    public record Marks(long introStart, long introEnd, long credits) {
        public Marks withIntro(long start, long end) {
            return new Marks(start, end, credits);
        }

        public Marks withCredits(long beforeTheEnd) {
            return new Marks(introStart, introEnd, beforeTheEnd);
        }

        public boolean hasIntro() {
            return introEnd > Math.max(0, introStart);
        }
    }

    public interface Store {
        /** {@link #NONE} removes the entry. */
        void marks(String series, Marks marks);
    }

    private final Store store;
    private final Map<String, Marks> items = new HashMap<>();

    public SeriesMarks(Store store) {
        this.store = store;
    }

    public void load(Map<String, Marks> saved) {
        saved.forEach(items::putIfAbsent);
    }

    public Marks get(String series) {
        return items.getOrDefault(series, NONE);
    }

    Map<String, Marks> all() {
        return new TreeMap<>(items);
    }

    void clear() {
        for (String series : all().keySet()) put(series, NONE);
        items.clear();
    }

    public void put(String series, Marks marks) {
        items.put(series, marks);
        store.marks(series, marks);
    }
}
