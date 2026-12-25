package dev.kadr;

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLDecoder;
import java.text.Normalizer;
import java.util.*;

/**
 * Connects playlist files with the library. An entry either is a network address or stands for a
 * video that already is in the library. No other local file is ever opened because of a list.
 */
public final class PlaylistMatcher {
    /**
     * @param uris in the order of the file
     * @param streams titles of addresses that may be new to the library
     * @param skipped number of entries without a playable video
     */
    public record Result(List<String> uris, Map<String, String> streams, int skipped) {}

    private record Known(String uri, List<String> path) {}

    private final Library library;
    private final MediaFiles files;

    public PlaylistMatcher(Library library, MediaFiles files) {
        this.library = library;
        this.files = files;
    }

    /**
     * @param base address the list was loaded from, for relative entries; empty for a local file
     */
    public Result match(PlaylistFile list, String base) {
        Map<String, List<Known>> names = new HashMap<>();
        for (Video video : library.list("", false)) {
            if (Library.stream(video.uri())) continue;
            List<String> path = path(address(video));
            if (!path.isEmpty())
                names.computeIfAbsent(path.get(path.size() - 1), unused -> new ArrayList<>())
                        .add(new Known(video.uri(), path));
        }
        Set<String> uris = new LinkedHashSet<>();
        Map<String, String> streams = new LinkedHashMap<>();
        int skipped = 0;
        for (PlaylistFile.Entry entry : list.entries()) {
            String stream = stream(entry.address(), base);
            String uri = stream != null ? stream : base.isEmpty() ? find(entry, names) : null;
            if (uri == null) skipped++;
            else {
                uris.add(uri);
                if (stream != null)
                    streams.put(uri, entry.title().isEmpty() ? title(uri) : entry.title());
            }
        }
        return new Result(new ArrayList<>(uris), streams, skipped);
    }

    /** Null unless the entry leads into the network. */
    private static String stream(String address, String base) {
        if (Library.stream(address)) return address;
        // Also stops file: and content: addresses, which never belong into a foreign list.
        if (base.isEmpty() || address.matches("[a-zA-Z][a-zA-Z0-9+.-]*:.*")) return null;
        try {
            String target = URI.create(base).resolve(address.replace(" ", "%20")).toString();
            return Library.stream(target) ? target : null;
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }

    private String find(PlaylistFile.Entry entry, Map<String, List<Known>> names) {
        String address = entry.address();
        if (address.startsWith("content:")) return library.get(address) == null ? null : address;
        boolean encoded = address.regionMatches(true, 0, "file:", 0, 5);
        String found = encoded ? null : closest(path(address), names);
        return found != null ? found : closest(path(decode(address)), names);
    }

    /** The video of that name whose folders agree best. */
    private static String closest(List<String> path, Map<String, List<Known>> names) {
        if (path.isEmpty()) return null;
        String best = null;
        int agreement = 0;
        for (Known known : names.getOrDefault(path.get(path.size() - 1), List.of())) {
            int common = 0;
            int most = Math.min(path.size(), known.path().size());
            while (common < most
                    && path.get(path.size() - 1 - common)
                            .equals(known.path().get(known.path().size() - 1 - common))) common++;
            if (common > agreement) {
                agreement = common;
                best = known.uri();
            }
        }
        return best;
    }

    private static List<String> path(String address) {
        String plain = address.replaceFirst("(?i)^file:/*", "").replace('\\', '/');
        ArrayDeque<String> path = new ArrayDeque<>();
        for (String part : Normalizer.normalize(plain, Normalizer.Form.NFC).split("/+")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..")) path.pollLast();
            else path.add(part.toLowerCase(Locale.ROOT));
        }
        return new ArrayList<>(path);
    }

    private static String decode(String address) {
        try {
            return URLDecoder.decode(address.replace("+", "%2B"), "UTF-8");
        } catch (IllegalArgumentException | UnsupportedEncodingException plain) {
            return address;
        }
    }

    public PlaylistFile export(String name, List<String> uris) {
        List<PlaylistFile.Entry> entries = new ArrayList<>();
        for (String uri : uris) {
            Video video = library.get(uri);
            // Nobody else could open the address of a video on a saved server.
            if (video != null && !Protocols.server(uri))
                entries.add(
                        new PlaylistFile.Entry(address(video), video.title(), video.duration()));
        }
        return new PlaylistFile(name, entries);
    }

    /** The path from the folder above the library's folder, so that lists work next to it. */
    private String address(Video video) {
        if (Library.stream(video.uri())) return video.uri();
        MediaFile file = files.get(video.uri());
        MediaFolder folder = files.folder(file.folder());
        StringBuilder path = new StringBuilder();
        if (folder != null && !folder.name().isEmpty()) path.append(folder.name()).append('/');
        if (!file.path().isEmpty()) path.append(file.path()).append('/');
        return path.append(video.title().replace('/', ' ')).toString();
    }

    /** A readable name for an address: the host and the path without query or fragment. */
    public static String title(String address) {
        try {
            URI uri = URI.create(address);
            String path = uri.getPath() == null ? "" : uri.getPath();
            return uri.getHost() == null ? path : uri.getHost() + path;
        } catch (IllegalArgumentException unusual) {
            return "";
        }
    }
}
