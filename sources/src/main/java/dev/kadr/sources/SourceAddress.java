package dev.kadr.sources;

import java.util.regex.Pattern;

/**
 * What the library stores for a video on a server. It stays the same when the server gets another
 * address or password, and it reveals neither.
 *
 * @param id see {@link Entry#id}
 */
public record SourceAddress(long server, String id) {
    public static final String SCHEME = "kadr";
    private static final Pattern FORM = Pattern.compile(SCHEME + "://(\\d{1,18})/(.+)");

    @Override
    public String toString() {
        return SCHEME + "://" + server + "/" + Paths.encode(id);
    }

    /** Null if it is any other address. */
    public static SourceAddress parse(String address) {
        var parts = FORM.matcher(address);
        return parts.matches()
                ? new SourceAddress(Long.parseLong(parts.group(1)), Paths.decode(parts.group(2)))
                : null;
    }
}
