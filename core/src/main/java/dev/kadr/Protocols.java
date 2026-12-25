package dev.kadr;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Which network addresses can be played. The table in docs/protokolle.md explains the choice. */
public final class Protocols {
    private static final Set<String> PLAYABLE =
            Set.of(
                    "http", "https", "rtsp", "rtp", "udp", "rtmp", "rtmpt", "mms", "mmsh", "mmst",
                    "rist", "smb", "sftp", "nfs");

    /** Videos on saved servers; how to reach them is found out right before playback. */
    private static final String SERVER = "kadr";


    /** Common ones that the bundled LibVLC was built without. */
    private static final Set<String> MISSING = Set.of("srt", "rtmps", "rtmpe", "rtmpte", "rtsps");

    private static final Pattern ADDRESS =
            Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]*)://[^\\s/]+.*", Pattern.DOTALL);
    private static final Pattern MULTICAST =
            Pattern.compile(
                    "(?:udp|rtp)://(?:[^@/\\s]*@)?(?:2(?:2[4-9]|3\\d)(?:\\.\\d{1,3}){3}|\\[ff[^\\]]*\\])"
                            + "(?::\\d+)?.*",
                    Pattern.CASE_INSENSITIVE);

    private Protocols() {}

    private static String scheme(String address) {
        var parts = ADDRESS.matcher(address);
        return parts.matches() ? parts.group(1).toLowerCase(Locale.ROOT) : "";
    }

    /** Whether it is a network address at all, playable or not. */
    public static boolean network(String address) {
        String scheme = scheme(address);
        return PLAYABLE.contains(scheme) || MISSING.contains(scheme) || SERVER.equals(scheme);
    }

    /** Whether it is a video on a saved server. */
    public static boolean server(String address) {
        return SERVER.equals(scheme(address));
    }

    public static boolean playable(String address) {
        return PLAYABLE.contains(scheme(address));
    }

    /** Sent to many at once, which Android only lets through on request. */
    public static boolean multicast(String address) {
        return MULTICAST.matcher(address).matches();
    }

    /**
     * Lets a udpxy server in the network turn multicast into HTTP.
     *
     * @param server such as http://192.168.1.1:4022, or empty to leave the address alone
     */
    public static String relayed(String address, String server) {
        if (server.isEmpty() || !multicast(address)) return address;
        String rest = address.substring(address.indexOf("://") + 3);
        String target = rest.substring(rest.indexOf('@') + 1).split("[/?]", 2)[0];
        String base = server.endsWith("/") ? server.substring(0, server.length() - 1) : server;
        return base + "/" + scheme(address) + "/" + target;
    }
}
