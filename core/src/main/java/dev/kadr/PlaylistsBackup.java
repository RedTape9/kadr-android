package dev.kadr;

import java.util.*;
import java.util.stream.Collectors;

/** Playlists and the rules of dynamic ones. */
public final class PlaylistsBackup implements BackupPart {
    private final Playlists lists;
    private final SmartPlaylists smart;

    public PlaylistsBackup(Playlists lists, SmartPlaylists smart) {
        this.lists = lists;
        this.smart = smart;
    }

    public String name() {
        return "playlists";
    }

    public Object save() {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> open = new LinkedHashMap<>(), rules = new LinkedHashMap<>();
        lists.all()
                .forEach(
                        (name, uris) ->
                                open.put(
                                        name,
                                        uris.stream()
                                                .filter(uri -> !Links.confidential(uri))
                                                .collect(Collectors.toList())));
        for (String name : smart.names()) rules.put(name, smart.get(name).encode());
        result.put("lists", open);
        result.put("rules", rules);
        return result;
    }

    /** Playlists with secret addresses once more as a whole, because their order matters. */
    public Object saveSecrets() {
        Map<String, Object> result = new LinkedHashMap<>();
        lists.all()
                .forEach(
                        (name, uris) -> {
                            if (uris.stream().anyMatch(Links::confidential)) result.put(name, uris);
                        });
        return result.isEmpty() ? null : result;
    }

    private static Map<String, List<String>> lists(Object data, Object secrets) {
        Map<String, List<String>> result = new TreeMap<>();
        for (Object part : new Object[] {Json.map(data).get("lists"), secrets})
            Json.map(part)
                    .forEach(
                            (name, uris) -> {
                                List<String> entries =
                                        Json.list(uris).stream()
                                                .map(Json::string)
                                                .filter(LibraryBackup::allowed)
                                                .collect(Collectors.toList());
                                if (valid(name) && !entries.isEmpty())
                                    result.put(name.toString().trim(), entries);
                            });
        return result;
    }

    private static Map<String, Filter> rules(Object data) {
        Map<String, Filter> result = new TreeMap<>();
        Json.map(Json.map(data).get("rules"))
                .forEach(
                        (name, text) -> {
                            Filter rule = Filter.decode(Json.string(text));
                            if (valid(name) && rule != null)
                                result.put(name.toString().trim(), rule);
                        });
        return result;
    }

    private static boolean valid(Object name) {
        return !name.toString().trim().isEmpty() && name.toString().length() <= 1000;
    }

    public int count(Object data, Object secrets) {
        return lists(data, secrets).size() + rules(data).size();
    }

    public void restore(Object data, Object secrets, boolean replace) {
        if (replace) {
            lists.all().keySet().forEach(lists::delete);
            smart.names().forEach(smart::delete);
        }
        Map<String, List<String>> present = lists.all();
        lists(data, secrets)
                .forEach(
                        (name, uris) -> {
                            List<String> all =
                                    new ArrayList<>(present.getOrDefault(name, List.of()));
                            all.addAll(uris);
                            lists.put(name, all);
                        });
        rules(data)
                .forEach(
                        (name, rule) -> {
                            if (!smart.exists(name) && !lists.exists(name)) smart.put(name, rule);
                        });
    }
}
