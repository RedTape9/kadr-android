package dev.kadr;

import java.util.*;

/** Typed access to saved preferences. Confined to one thread. */
public final class Settings {
    public interface Store {
        /** Returns null for a key that was never written. */
        String read(String key);

        /** Null removes the key. */
        void write(String key, String value);

        void clear();
    }

    private final Store store;
    private final List<Runnable> listeners = new ArrayList<>();

    public Settings(Store store) {
        this.store = store;
    }

    public <T> T get(Setting<T> setting) {
        return setting.read(store.read(setting.key()));
    }

    public <T> void set(Setting<T> setting, T value) {
        T allowed = setting.limit(value);
        if (allowed.equals(get(setting))) return;
        store.write(setting.key(), allowed.toString());
        changed();
    }

    public void reset(Setting<?> setting) {
        store.write(setting.key(), null);
        changed();
    }

    public void reset() {
        store.clear();
        changed();
    }

    /** Takes over written forms, null for none. Values nobody understands count as unset. */
    void write(Map<String, String> changes) {
        changes.forEach(store::write);
        changed();
    }

    public void listen(Runnable listener) {
        listeners.add(listener);
    }

    public void unlisten(Runnable listener) {
        listeners.remove(listener);
    }

    private void changed() {
        new ArrayList<>(listeners).forEach(Runnable::run);
    }
}
