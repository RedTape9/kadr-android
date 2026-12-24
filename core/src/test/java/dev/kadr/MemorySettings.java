package dev.kadr;

import java.util.Map;

record MemorySettings(Map<String, String> saved) implements Settings.Store {
    public String read(String key) {
        return saved.get(key);
    }

    public void write(String key, String value) {
        if (value == null) saved.remove(key);
        else saved.put(key, value);
    }

    public void clear() {
        saved.clear();
    }
}
