package dev.kadr.iptv;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Decides which addresses of a stranger's list may be used. */
final class ListAddress {
    private static final Set<String> SCHEMES =
            Set.of(
                    "http", "https", "rtsp", "rtsps", "rtmp", "rtmps", "rtmpt", "rtmpe", "rtp",
                    "udp", "mms", "mmsh", "mmst", "srt", "rist");
    private static final Pattern ABSOLUTE = Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]*):.*");
    private static final int LONGEST = 8192;

    private ListAddress() {}

    /**
     * Refuses everything that is not a network address, such as local files.
     *
     * @param base address of the list, to complete relative ones, or empty
     * @return null if it is refused
     */
    static String complete(String address, String base) {
        if (address.isEmpty() || address.length() > LONGEST) return null;
        var scheme = ABSOLUTE.matcher(address);
        if (scheme.matches())
            return SCHEMES.contains(scheme.group(1).toLowerCase(Locale.ROOT))
                            && address.startsWith("//", scheme.end(1) + 1)
                            && address.length() > scheme.end(1) + 3
                    ? address
                    : null;
        if (base.isEmpty()) return null;
        try {
            return URI.create(base).resolve(address.replace(" ", "%20")).toString();
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }
}
