package dev.kadr;

import java.util.*;
import java.util.stream.Collectors;

/** Playlists as far as their videos work on every device, and the rules of dynamic ones. */
public final class PlaylistSync implements SyncPart {
    private static final String LIST = "playlist", RULE = "rule";
    private static final int MOST = 100_000;
    private final Playlists lists;
    private final SmartPlaylists smart;

    public PlaylistSync(Playlists lists, SmartPlaylists smart) {
        this.lists = lists;
        this.smart = smart;
    }

    @Override
    public Set<String> types() {
        return Set.of(LIST, RULE);
    }

    @Override
    public Content collect() {
        List<SyncItem> items = new ArrayList<>();
        lists.all()
                .forEach(
                        (name, uris) -> {
                            List<String> portable = portable(uris);
                            if (!portable.isEmpty()) items.add(new SyncItem(LIST, name, portable));
                        });
        for (String name : smart.names())
            items.add(new SyncItem(RULE, name, smart.get(name).encode()));
        return new Content(items, true);
    }

    private static List<String> portable(List<String> uris) {
        return uris.stream().filter(LibrarySync::portable).collect(Collectors.toList());
    }

    @Override
    public void apply(List<SyncItem> changed, List<SyncItem> removed) {
        for (SyncItem item : removed)
            if (item.type().equals(LIST)) put(item.id(), List.of());
            else smart.delete(item.id());
        for (SyncItem item : changed) {
            String name = item.id();
            if (name.trim().isEmpty() || !name.equals(name.trim()) || name.length() > 1000) continue;
            if (item.type().equals(LIST))
                put(
                        name,
                        portable(
                                Json.list(item.data()).stream()
                                        .limit(MOST)
                                        .map(Json::string)
                                        .collect(Collectors.toList())));
            else {
                Filter rule = Filter.decode(Json.string(item.data()));
                if (rule != null) smart.put(name, rule);
            }
        }
    }

    /** Files of this device stay in the list, behind what all devices have. */
    private void put(String name, List<String> shared) {
        List<String> entries = new ArrayList<>(shared);
        for (String uri : lists.all().getOrDefault(name, List.of()))
            if (!LibrarySync.portable(uri)) entries.add(uri);
        lists.put(name, entries);
    }
}
