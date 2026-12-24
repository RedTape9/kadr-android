package dev.kadr.iptv;

import java.util.*;

/**
 * One way to play a channel, movie or episode.
 *
 * @param address as stored; pass it through {@link IptvSource#resolve} before playback
 * @param label tells variants apart, such as FHD, or empty
 * @param headers HTTP headers to send, such as User-Agent, Referer and Cookie
 * @param options harmless player options from the list, see {@link #OPTIONS}
 */
public record Stream(
        String address, String label, Map<String, String> headers, Map<String, String> options) {
    /** Lists are untrusted, and options such as sout could write files. */
    public static final Set<String> OPTIONS =
            Set.of("network-caching", "live-caching", "http-reconnect", "program");

    public Stream(String address) {
        this(address, "", Map.of(), Map.of());
    }

    public Stream withAddress(String other) {
        return new Stream(other, label, headers, options);
    }

    /**
     * Media options for LibVLC. It only knows options for the user agent and the referrer; other
     * headers have to be sent by whoever fetches the stream.
     */
    public List<String> vlcOptions() {
        List<String> result = new ArrayList<>();
        headers.forEach(
                (name, value) -> {
                    if (name.equalsIgnoreCase("User-Agent"))
                        result.add(":http-user-agent=" + value);
                    if (name.equalsIgnoreCase("Referer")) result.add(":http-referrer=" + value);
                });
        options.forEach(
                (name, value) -> {
                    if (OPTIONS.contains(name)) result.add(":" + name + "=" + value);
                });
        return result;
    }

    /** Headers and options as text, one per line, for {@link #restore}. */
    public String extras() {
        StringBuilder result = new StringBuilder();
        headers.forEach((name, value) -> line(result, name, ": ", value));
        options.forEach((name, value) -> line(result, ":" + name, "=", value));
        return result.toString();
    }

    private static void line(StringBuilder to, String name, String separator, String value) {
        to.append(Names.line(name)).append(separator).append(Names.line(value)).append('\n');
    }

    public static Stream restore(String address, String label, String extras) {
        if (extras.isEmpty()) return new Stream(address, label, Map.of(), Map.of());
        Map<String, String> headers = new LinkedHashMap<>();
        Map<String, String> options = new LinkedHashMap<>();
        for (String line : extras.split("\n")) {
            boolean option = line.startsWith(":");
            String separator = option ? "=" : ": ";
            int at = line.indexOf(separator);
            if (at < 1) continue;
            (option ? options : headers)
                    .put(line.substring(option ? 1 : 0, at), line.substring(at + separator.length()));
        }
        return new Stream(address, label, headers, options);
    }
}
