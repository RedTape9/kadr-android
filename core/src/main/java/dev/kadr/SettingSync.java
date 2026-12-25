package dev.kadr;

import java.util.*;

/** Chosen settings that make sense on every device, such as the order of lists. */
public final class SettingSync implements SyncPart {
    private static final String SETTING = "setting";
    private final Settings settings;
    private final Map<String, Setting<?>> shared = new LinkedHashMap<>();

    public SettingSync(Settings settings, List<Setting<?>> shared) {
        this.settings = settings;
        for (Setting<?> setting : shared) this.shared.put(setting.key(), setting);
    }

    @Override
    public Set<String> types() {
        return Set.of(SETTING);
    }

    @Override
    public Content collect() {
        List<SyncItem> items = new ArrayList<>();
        shared.forEach(
                (key, setting) -> {
                    Object value = settings.get(setting);
                    if (!value.equals(setting.fallback()))
                        items.add(new SyncItem(SETTING, key, value.toString()));
                });
        return new Content(items, true);
    }

    @Override
    public void apply(List<SyncItem> changed, List<SyncItem> removed) {
        Map<String, String> changes = new HashMap<>();
        for (SyncItem item : removed) if (shared.containsKey(item.id())) changes.put(item.id(), null);
        for (SyncItem item : changed)
            if (shared.containsKey(item.id())) changes.put(item.id(), Json.string(item.data()));
        if (!changes.isEmpty()) settings.write(changes);
    }
}
