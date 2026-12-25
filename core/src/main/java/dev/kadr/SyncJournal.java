package dev.kadr;

import java.util.*;

/**
 * When this device has changed what, compared with the last look. It knows contents only by their
 * fingerprint. The time of a change is that of the first look after it, so look often.
 */
public final class SyncJournal {
    /** Older than every real change: what was there before the first exchange gives way. */
    static final long BEFORE = 1;

    /**
     * @param seen fingerprint of the item on this device, or null if it is not here
     * @param removed whether it is gone everywhere, not only here
     */
    record Mark(long time, String device, String type, String seen, boolean removed) {}

    final Map<String, Mark> marks = new HashMap<>();
    final String device;

    public SyncJournal(String device) {
        this.device = device;
    }

    /** Whether this device has not taken part yet. */
    public boolean fresh() {
        return marks.isEmpty();
    }

    /**
     * Records what has changed on this device.
     *
     * @param complete types of which everything was collected
     */
    void note(Map<String, SyncItem> present, Set<String> complete, long now) {
        boolean first = marks.isEmpty();
        present.forEach(
                (key, item) -> {
                    Mark known = marks.get(key);
                    String seen = item.fingerprint();
                    if (known != null && seen.equals(known.seen())) return;
                    long time = first ? Math.max(BEFORE, item.time()) : time(known, item, now);
                    marks.put(key, new Mark(time, device, item.type(), seen, false));
                });
        for (var entry : marks.entrySet()) {
            Mark mark = entry.getValue();
            boolean gone = mark.seen() != null && !present.containsKey(entry.getKey());
            if (gone && complete.contains(mark.type()))
                entry.setValue(
                        new Mark(time(mark, null, now), device, mark.type(), null, true));
        }
    }

    /** Later than what is known, even if the clock of another device is ahead. */
    private static long time(Mark known, SyncItem item, long now) {
        long time = item != null && item.time() > 0 ? Math.min(item.time(), now) : now;
        return known == null ? time : Math.max(time, known.time() + 1);
    }

    /** What this device says about an item, or null if it has nothing to say. */
    SyncDocument.Stamp stamp(String key, SyncItem present) {
        Mark mark = marks.get(key);
        if (mark == null) return null;
        if (mark.removed()) return new SyncDocument.Stamp(mark.time(), mark.device(), null);
        if (mark.seen() == null || present == null) return null;
        return new SyncDocument.Stamp(mark.time(), mark.device(), present);
    }

    /**
     * Continues from what all have agreed on.
     *
     * @param touched items that were changed here just now
     * @param present after that
     */
    void adopt(SyncDocument agreed, Set<String> touched, Map<String, SyncItem> present) {
        Map<String, Mark> next = new HashMap<>();
        agreed.stamps.forEach(
                (key, stamp) -> {
                    Mark known = marks.get(key);
                    SyncItem here = present.get(key);
                    // Otherwise a change made just now would go unnoticed.
                    String seen =
                            known != null && !touched.contains(key)
                                    ? known.seen()
                                    : here == null ? null : here.fingerprint();
                    String type =
                            stamp.item() != null
                                    ? stamp.item().type()
                                    : known != null ? known.type() : "";
                    next.put(
                            key,
                            new Mark(
                                    stamp.time(),
                                    stamp.device(),
                                    type,
                                    seen,
                                    stamp.item() == null));
                });
        marks.clear();
        marks.putAll(next);
    }

    public String write() {
        Map<String, Object> entries = new LinkedHashMap<>();
        marks.forEach(
                (key, mark) ->
                        entries.put(
                                key,
                                Arrays.asList(
                                        mark.time(),
                                        mark.device(),
                                        mark.type(),
                                        mark.seen(),
                                        mark.removed())));
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("device", device);
        file.put("marks", entries);
        return Json.write(file);
    }

    /**
     * @throws IllegalArgumentException if it is damaged
     */
    public static SyncJournal read(String text) {
        Map<?, ?> file = Json.map(Json.read(text));
        String device = Json.string(file.get("device"));
        if (device.isEmpty()) throw new IllegalArgumentException("No journal");
        SyncJournal result = new SyncJournal(device);
        Json.map(file.get("marks"))
                .forEach(
                        (key, value) -> {
                            List<?> mark = Json.list(value);
                            if (mark.size() != 5) throw new IllegalArgumentException("Damaged");
                            result.marks.put(
                                    key.toString(),
                                    new Mark(
                                            Json.number(mark.get(0)),
                                            Json.string(mark.get(1)),
                                            Json.string(mark.get(2)),
                                            mark.get(3) instanceof String seen ? seen : null,
                                            Json.flag(mark.get(4))));
                        });
        return result;
    }
}
