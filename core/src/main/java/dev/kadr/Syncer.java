package dev.kadr;

import java.io.IOException;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

/**
 * Brings this device and a file that all devices of the user can reach into line. docs/abgleich.md
 * explains the rules. Every method blocks.
 */
public final class Syncer {
    /** Where the encrypted file is. */
    public interface Store {
        /** Null if there is no file yet. */
        Copy read() throws IOException;

        /**
         * @param replaced what was read before, or null
         * @return false if somebody else was faster
         */
        boolean write(String text, Copy replaced) throws IOException;
    }

    /**
     * @param version changes with the file, or empty
     */
    public record Copy(String text, String version) {}

    /**
     * @param received how many items other devices have changed
     */
    public record Result(int received, boolean sent) {}

    /** After this time a removed item is forgotten, and a device away for longer brings it back. */
    static final long KEPT = 180 * 86_400_000L;

    private static final int ATTEMPTS = 5;
    private final List<SyncPart> parts;
    private final LongSupplier clock;

    public Syncer(List<SyncPart> parts, LongSupplier clock) {
        this.parts = parts;
        this.clock = clock;
    }

    /** Only looks for changes on this device, without the network. */
    public void note(SyncJournal journal) throws IOException {
        look(journal);
    }

    private Map<String, SyncItem> look(SyncJournal journal) throws IOException {
        Set<String> complete = new HashSet<>();
        Map<String, SyncItem> present = collect(complete);
        journal.note(present, complete, clock.getAsLong());
        return present;
    }

    private Map<String, SyncItem> collect(Set<String> complete) throws IOException {
        Map<String, SyncItem> result = new LinkedHashMap<>();
        for (SyncPart part : parts) {
            SyncPart.Content content = part.collect();
            for (SyncItem item : content.items()) result.put(item.key(), item);
            if (content.complete()) complete.addAll(part.types());
        }
        return result;
    }

    /** What the others have; for looking at it before the first exchange. */
    public static List<SyncItem> peek(Copy copy, char[] password) throws BackupException {
        return SyncDocument.read(copy.text(), password).stamps.values().stream()
                .map(SyncDocument.Stamp::item)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
    }

    /**
     * @throws BackupException if the file cannot be read with this password; nothing has changed
     */
    public Result run(SyncJournal journal, Store store, char[] password)
            throws IOException, BackupException {
        int received = 0;
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            Copy copy = store.read();
            SyncDocument others =
                    copy == null
                            ? new SyncDocument()
                            : SyncDocument.read(copy.text(), password);
            Merged merged = merge(journal, others);
            received += merged.received();
            SyncDocument agreed = merged.agreed();
            if (copy != null && agreed.same(others)) return new Result(received, false);
            if (store.write(agreed.write(password), copy)) return new Result(received, true);
        }
        throw new IOException("Too many devices at once");
    }

    private record Merged(SyncDocument agreed, int received) {}

    private Merged merge(SyncJournal journal, SyncDocument others) throws IOException {
        Map<String, SyncItem> present = look(journal);
        SyncDocument agreed = new SyncDocument();
        List<SyncDocument.Stamp> changed = new ArrayList<>();
        List<SyncItem> removed = new ArrayList<>();
        Set<String> keys = new LinkedHashSet<>(others.stamps.keySet()), touched = new HashSet<>();
        keys.addAll(journal.marks.keySet());
        long oldest = clock.getAsLong() - KEPT;
        for (String key : keys) {
            SyncDocument.Stamp theirs = others.stamps.get(key);
            SyncItem here = present.get(key);
            SyncDocument.Stamp own = journal.stamp(key, here);
            boolean ownCounts = own != null && (theirs == null || own.counts() && own.beats(theirs));
            SyncDocument.Stamp winner = ownCounts ? own : theirs;
            if (winner == null || winner.item() == null && winner.time() < oldest) continue;
            agreed.stamps.put(key, winner);
            if (ownCounts) continue;
            boolean known =
                    own != null
                            && own.time() == theirs.time()
                            && own.device().equals(theirs.device());
            if (known) continue;
            if (winner.item() == null) {
                if (here != null && touched.add(key)) removed.add(here);
            } else if (here == null || !winner.item().data().equals(here.data())) {
                touched.add(key);
                changed.add(winner);
            } else touched.add(key);
        }
        changed.sort(Comparator.comparingLong(SyncDocument.Stamp::time));
        for (SyncPart part : parts) {
            List<SyncItem> mine =
                    changed.stream()
                            .map(SyncDocument.Stamp::item)
                            .filter(item -> part.types().contains(item.type()))
                            .collect(Collectors.toList());
            List<SyncItem> gone =
                    removed.stream()
                            .filter(item -> part.types().contains(item.type()))
                            .collect(Collectors.toList());
            if (!mine.isEmpty() || !gone.isEmpty()) part.apply(mine, gone);
        }
        Map<String, SyncItem> after = touched.isEmpty() ? present : collect(new HashSet<>());
        journal.adopt(agreed, touched, after);
        int received = removed.size();
        // What could not be taken over does not count.
        for (SyncDocument.Stamp stamp : changed)
            if (after.containsKey(stamp.item().key())) received++;
        return new Merged(agreed, received);
    }
}
