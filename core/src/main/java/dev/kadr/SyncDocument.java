package dev.kadr;

import java.util.*;

/**
 * What the devices have agreed on so far. Outside of the app it only exists encrypted. Removed
 * items leave a mark, so that a device that has been away does not bring them back.
 */
final class SyncDocument {
    /** Only raised if older versions of the app could misunderstand the file. */
    private static final int VERSION = 1;

    private static final String FORMAT = "kadr-sync";
    private static final int MOST = 300_000;

    /**
     * @param item null if it was removed
     */
    record Stamp(long time, String device, SyncItem item) {
        /** What was there before the first exchange never replaces anything. */
        boolean counts() {
            return time > SyncJournal.BEFORE;
        }

        /** The later change counts; for equal times all devices have to choose the same. */
        boolean beats(Stamp other) {
            return time != other.time ? time > other.time : device.compareTo(other.device) > 0;
        }

        /** The time does not matter for being the same. */
        boolean same(Stamp other) {
            return other != null
                    && time == other.time
                    && device.equals(other.device)
                    && (item == null
                            ? other.item == null
                            : other.item != null && item.data().equals(other.item.data()));
        }
    }

    final Map<String, Stamp> stamps = new LinkedHashMap<>();

    boolean same(SyncDocument other) {
        if (!stamps.keySet().equals(other.stamps.keySet())) return false;
        for (var entry : stamps.entrySet())
            if (!entry.getValue().same(other.stamps.get(entry.getKey()))) return false;
        return true;
    }

    private static String purpose(long version) {
        return FORMAT + "/" + version;
    }

    String write(char[] password) {
        Map<String, Object> entries = new LinkedHashMap<>();
        stamps.forEach(
                (key, stamp) -> {
                    List<Object> entry = new ArrayList<>(List.of(stamp.time(), stamp.device()));
                    if (stamp.item() != null)
                        entry.addAll(
                                Arrays.asList(
                                        stamp.item().type(),
                                        stamp.item().id(),
                                        stamp.item().data()));
                    entries.put(key, entry);
                });
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("format", FORMAT);
        file.put("version", (long) VERSION);
        file.put("sealed", Sealed.seal(Json.write(entries), password, purpose(VERSION)));
        return Json.write(file);
    }

    static SyncDocument read(String text, char[] password) throws BackupException {
        try {
            Map<?, ?> file = Json.map(Json.read(text));
            long version = Json.number(file.get("version"));
            if (!FORMAT.equals(file.get("format")) || version < 1)
                throw new BackupException(BackupException.Reason.DAMAGED);
            if (version > VERSION) throw new BackupException(BackupException.Reason.NEWER);
            SyncDocument result = new SyncDocument();
            Map<?, ?> entries =
                    Json.map(
                            Json.read(Sealed.open(
                                            Json.map(file.get("sealed")),
                                            password,
                                            purpose(version))));
            if (entries.size() > MOST) throw new BackupException(BackupException.Reason.DAMAGED);
            entries.forEach((key, entry) -> result.add(key.toString(), Json.list(entry)));
            return result;
        } catch (IllegalArgumentException damaged) {
            throw new BackupException(BackupException.Reason.DAMAGED);
        }
    }

    private void add(String key, List<?> entry) {
        if (entry.size() != 2 && entry.size() != 5) return;
        long time = Json.number(entry.get(0));
        String device = Json.string(entry.get(1));
        SyncItem item =
                entry.size() == 2
                        ? null
                        : new SyncItem(
                                Json.string(entry.get(2)),
                                Json.string(entry.get(3)),
                                entry.get(4),
                                time);
        // The name of an item has to fit, or it could never be found again.
        if (time > 0 && (item == null || item.key().equals(key)))
            stamps.put(key, new Stamp(time, device, item));
    }
}
