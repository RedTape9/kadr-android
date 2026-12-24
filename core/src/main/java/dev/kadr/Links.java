package dev.kadr;

import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Judges addresses and files that come from other apps. */
public final class Links {
    private static final int MOST = 200, LONGEST = 8192;
    private static final Pattern ADDRESS = Pattern.compile("[a-zA-Z][a-zA-Z0-9+.-]*://[^\\s<>\"]+");
    private static final Set<String> PLAYLISTS = Set.of("m3u", "m3u8", "pls", "xspf");
    private static final Set<String> PLAYLIST_TYPES =
            Set.of(
                    "audio/x-mpegurl",
                    "audio/mpegurl",
                    "application/x-mpegurl",
                    "application/mpegurl",
                    "application/vnd.apple.mpegurl",
                    "audio/x-scpls",
                    "application/pls+xml",
                    "application/xspf+xml");
    private static final Pattern SECRET_KEY =
            Pattern.compile(
                    ".*(token|passw|pwd|secret|auth|signature|api_?key|username|session).*|"
                            + "(key|sig|user|login|pass|hash|sid)",
                    Pattern.CASE_INSENSITIVE);
    // Address of a channel or film at an Xtream server: type, user, password, number.
    private static final Pattern XTREAM =
            Pattern.compile("(/(live|movie|series|timeshift))?/[^/]+/[^/]+(/.*)?/\\d+(\\.\\w{2,4})?");

    private Links() {}

    /** Whether the address may be stored and played. */
    public static boolean playable(String address) {
        return address.length() <= LONGEST && Library.stream(address);
    }

    /** Playable addresses in a shared text. */
    public static List<String> find(String text) {
        Set<String> found = new LinkedHashSet<>();
        Matcher address = ADDRESS.matcher(text);
        while (address.find() && found.size() < MOST) {
            String link = trim(address.group());
            if (playable(link)) found.add(link);
        }
        return new ArrayList<>(found);
    }

    /** Punctuation after an address belongs to the sentence around it. */
    private static String trim(String link) {
        int end = link.length();
        while (end > 0) {
            char last = link.charAt(end - 1);
            boolean opened = last == ')' && link.lastIndexOf('(', end) >= 0;
            if (opened || ".,;:!?)]}'»”’*".indexOf(last) < 0) break;
            end--;
        }
        return link.substring(0, end);
    }

    /**
     * @param name of a file, may be empty
     * @param mime may be null
     */
    public static boolean isPlaylist(String name, String mime) {
        if (mime != null && PLAYLIST_TYPES.contains(mime.toLowerCase(Locale.ROOT))) return true;
        return PLAYLISTS.contains(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
    }

    /** Whether an HTTP address probably leads to a playlist instead of a video. */
    public static boolean isPlaylist(String address) {
        if (!address.regionMatches(true, 0, "http", 0, 4)) return false;
        try {
            URI uri = URI.create(address);
            String path = uri.getPath() == null ? "" : uri.getPath();
            String query = uri.getQuery() == null ? "" : uri.getQuery();
            return isPlaylist(path, null) || query.matches("(?i)(.*&)?type=m3u.*");
        } catch (IllegalArgumentException unusual) {
            return false;
        }
    }

    /** Whether an address seems to contain a login or another key that should stay private. */
    public static boolean confidential(String address) {
        if (!Protocols.network(address)) return false;
        try {
            URI uri = URI.create(address);
            if (uri.getUserInfo() != null && !uri.getUserInfo().isEmpty()) return true;
            if (uri.getPath() != null && XTREAM.matcher(uri.getPath()).matches()) return true;
            if (uri.getRawQuery() == null) return false;
            for (String part : uri.getRawQuery().split("[&;]"))
                if (SECRET_KEY.matcher(part.split("=", 2)[0]).matches()) return true;
            return false;
        } catch (IllegalArgumentException unreadable) {
            return true;
        }
    }
}
