package dev.kadr;

import java.util.*;
import java.util.function.Supplier;

/** Written forms of all settings, so that those of later packages are included. */
public final class SettingsBackup implements BackupPart {
    private final Settings settings;
    private final Supplier<Map<String, String>> written;

    /**
     * @param written what was saved so far by key
     */
    public SettingsBackup(Settings settings, Supplier<Map<String, String>> written) {
        this.settings = settings;
        this.written = written;
    }

    /** The app's lock belongs to this device, and a file must not be able to change it. */
    private static boolean allowed(String key) {
        return key.matches("[a-zA-Z0-9_.-]{1,64}") && !key.matches("(pin|lock|private).*");
    }

    private static Map<String, String> read(Object data) {
        Map<String, String> result = new TreeMap<>();
        Json.map(data)
                .forEach(
                        (key, value) -> {
                            if (value instanceof String text
                                    && text.length() <= 10_000
                                    && allowed(key.toString())) result.put(key.toString(), text);
                        });
        return result;
    }

    public String name() {
        return "settings";
    }

    public Object save() {
        return read(written.get());
    }

    public Object saveSecrets() {
        return null;
    }

    public int count(Object data, Object secrets) {
        return read(data).size();
    }

    public void restore(Object data, Object secrets, boolean replace) {
        Map<String, String> changes = new HashMap<>();
        if (replace) read(written.get()).keySet().forEach(key -> changes.put(key, null));
        changes.putAll(read(data));
        settings.write(changes);
    }
}
