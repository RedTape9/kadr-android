package dev.kadr;

import java.util.*;

/** Choices per video, written through to their store. Confined to one thread. */
public final class Remembered {
    public interface Store {
        /** {@link VideoChoices#NONE} removes the entry. */
        void remember(String uri, VideoChoices choices);

        void forgetChoices();
    }

    private final Store store;
    private final Map<String, VideoChoices> items = new HashMap<>();

    public Remembered(Store store) {
        this.store = store;
    }

    public void load(Map<String, VideoChoices> saved) {
        saved.forEach(items::putIfAbsent);
    }

    public VideoChoices get(String uri) {
        return items.getOrDefault(uri, VideoChoices.NONE);
    }

    void put(String uri, VideoChoices choices) {
        if (choices.equals(get(uri))) return;
        items.put(uri, choices);
        store.remember(uri, choices);
    }

    public void forget(String uri) {
        put(uri, VideoChoices.NONE);
        items.remove(uri);
    }

    public void forgetAll() {
        items.clear();
        store.forgetChoices();
    }
}
