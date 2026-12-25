package dev.kadr;

import java.io.IOException;
import java.util.*;

/**
 * The private area. A hidden video only disappears from this app; a sealed one is an encrypted
 * copy. The whole list is one text, which its store protects. Safe to use from any thread;
 * changes write to the store and may take a while.
 */
public final class PrivateVideos {
    /**
     * @param source address of the original, which stays out of the library
     */
    public record Entry(
            String id, String source, String title, long size, boolean sealed, byte[] key) {
        public static Entry hidden(String id, String source, String title, long size) {
            return new Entry(id, source, title, size, false, new byte[0]);
        }

        public static Entry sealed(
                String id, String source, String title, long size, byte[] key) {
            return new Entry(id, source, title, size, true, key);
        }

        /** Keys must not end up in logs. */
        @Override
        public String toString() {
            return "Entry";
        }
    }

    public interface Store {
        /**
         * Returns null if nothing was ever written.
         *
         * @throws IOException if there is something that cannot be read
         */
        String read() throws IOException;

        /**
         * @throws IllegalStateException if it could not be protected and written
         */
        void write(String text);
    }

    private final Store store;
    // Replaced as a whole, so that the main thread never waits for the store.
    private volatile Map<String, Entry> items = Collections.emptyMap();
    private volatile Set<String> sources = Collections.emptySet();
    private volatile boolean ready;

    public PrivateVideos(Store store) {
        this.store = store;
    }

    public synchronized void load() throws IOException {
        String text = store.read();
        Map<String, Entry> loaded = new LinkedHashMap<>();
        if (text != null)
            try {
                for (Object item : Json.list(Json.read(text))) {
                    Entry entry = read(Json.map(item));
                    loaded.put(entry.id(), entry);
                }
            } catch (IllegalArgumentException damaged) {
                throw new IOException("Damaged list");
            }
        use(loaded);
        ready = true;
    }

    private static Entry read(Map<?, ?> item) {
        return new Entry(
                Json.string(item.get("id")),
                Json.string(item.get("source")),
                Json.string(item.get("title")),
                Json.number(item.get("size")),
                Json.flag(item.get("sealed")),
                Base64.getDecoder().decode(Json.string(item.get("key"))));
    }

    private void use(Map<String, Entry> changed) {
        Set<String> addresses = new HashSet<>();
        for (Entry entry : changed.values()) addresses.add(entry.source());
        items = Collections.unmodifiableMap(changed);
        sources = addresses;
    }

    private void save(Map<String, Entry> changed) {
        if (!ready) throw new IllegalStateException("The list was not read");
        List<Object> list = new ArrayList<>();
        for (Entry entry : changed.values()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", entry.id());
            item.put("source", entry.source());
            item.put("title", entry.title());
            item.put("size", entry.size());
            item.put("sealed", entry.sealed());
            item.put("key", Base64.getEncoder().encodeToString(entry.key()));
            list.add(item);
        }
        store.write(Json.write(list));
        use(changed);
    }

    /** False until the list was read. Then nothing may be added, or older entries were lost. */
    public boolean ready() {
        return ready;
    }

    public List<Entry> all() {
        return new ArrayList<>(items.values());
    }

    public Entry get(String id) {
        return items.get(id);
    }

    public synchronized void add(Entry entry) {
        Map<String, Entry> changed = new LinkedHashMap<>(items);
        changed.put(entry.id(), entry);
        save(changed);
    }

    public synchronized void remove(String id) {
        Map<String, Entry> changed = new LinkedHashMap<>(items);
        if (changed.remove(id) != null) save(changed);
    }

    /** Whether an address must not appear in the library. */
    public boolean excludes(String uri) {
        return sources.contains(uri);
    }
}
