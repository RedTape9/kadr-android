package dev.kadr;

import java.util.*;
import java.util.stream.Collectors;

/** Playlists that contain whatever currently matches their rule. Confined to one thread. */
public final class SmartPlaylists {
    public interface Store {
        /** A null rule removes the playlist. */
        void saveRule(String name, Filter rule);
    }

    private final Store store;
    private final Map<String, Filter> rules = new HashMap<>();

    public SmartPlaylists(Store store) {
        this.store = store;
    }

    public void load(Map<String, Filter> saved) {
        rules.putAll(saved);
    }

    public List<String> names() {
        return rules.keySet().stream()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.toList());
    }

    public boolean exists(String name) {
        return rules.containsKey(name.trim());
    }

    /** Null if there is no such playlist. */
    public Filter get(String name) {
        return rules.get(name);
    }

    public void put(String name, Filter rule) {
        String key = name.trim();
        if (key.isEmpty()) throw new IllegalArgumentException("Empty playlist name");
        if (!rule.equals(rules.put(key, rule))) store.saveRule(key, rule);
    }

    /** Returns false if the new name is empty or taken. */
    public boolean rename(String name, String changed) {
        String key = changed.trim();
        if (key.equals(name)) return true;
        if (key.isEmpty() || !rules.containsKey(name) || rules.containsKey(key)) return false;
        put(key, rules.get(name));
        delete(name);
        return true;
    }

    public void delete(String name) {
        if (rules.remove(name) != null) store.saveRule(name, null);
    }
}
