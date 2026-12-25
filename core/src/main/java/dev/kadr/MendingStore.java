package dev.kadr;

import java.io.IOException;

/**
 * Finishes an upload that broke off. Storage without atomic writing keeps only the beginning then,
 * which no device could read any more.
 */
public final class MendingStore implements Syncer.Store {
    /** Keeps one text on this device, also if the app is ended. */
    public interface Slot {
        /** Null if it is empty. */
        String read();

        /**
         * @param text null empties it
         */
        void write(String text) throws IOException;
    }

    private final Syncer.Store store;
    private final Slot unfinished;

    public MendingStore(Syncer.Store store, Slot unfinished) {
        this.store = store;
        this.unfinished = unfinished;
    }

    @Override
    public Syncer.Copy read() throws IOException {
        Syncer.Copy copy = store.read();
        String whole = unfinished.read();
        if (whole == null || copy == null) return copy;
        boolean cut = copy.text().length() < whole.length() && whole.startsWith(copy.text());
        if (!cut || !store.write(whole, copy)) {
            // It arrived after all, or somebody else has replaced it.
            unfinished.write(null);
            return cut ? store.read() : copy;
        }
        unfinished.write(null);
        return store.read();
    }

    @Override
    public boolean write(String text, Syncer.Copy replaced) throws IOException {
        unfinished.write(text);
        boolean written = store.write(text, replaced);
        unfinished.write(null);
        return written;
    }
}
