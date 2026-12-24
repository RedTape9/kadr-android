package dev.kadr;

import java.util.*;

/** Robolectric has no Android Keystore. */
final class MemorySecrets implements SecretStore {
    final Map<String, String> values = new HashMap<>();

    public void put(String name, String value) {
        values.put(name, value);
    }

    public String get(String name) {
        return values.get(name);
    }

    public void remove(String name) {
        values.remove(name);
    }
}
