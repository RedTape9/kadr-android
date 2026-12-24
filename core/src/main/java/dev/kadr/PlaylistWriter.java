package dev.kadr;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Writes playlists as text in UTF-8. */
public final class PlaylistWriter {
    private PlaylistWriter() {}

    public static String write(PlaylistFile list, PlaylistFile.Format format) {
        return switch (format) {
            case M3U -> m3u(list);
            case XSPF -> xspf(list);
            case PLS -> pls(list);
        };
    }

    private static String m3u(PlaylistFile list) {
        StringBuilder out = new StringBuilder("#EXTM3U\n");
        if (!list.name().isEmpty()) out.append("#PLAYLIST:").append(line(list.name())).append('\n');
        for (PlaylistFile.Entry entry : list.entries()) {
            out.append("#EXTINF:").append(seconds(entry)).append(',').append(line(entry.title()));
            out.append('\n');
            // A name may begin like a comment.
            if (entry.address().startsWith("#")) out.append("./");
            out.append(line(entry.address())).append('\n');
        }
        return out.toString();
    }

    private static String pls(PlaylistFile list) {
        StringBuilder out = new StringBuilder("[playlist]\n");
        int number = 0;
        for (PlaylistFile.Entry entry : list.entries()) {
            number++;
            out.append("File").append(number).append('=').append(line(entry.address()));
            out.append("\nTitle").append(number).append('=').append(line(entry.title()));
            out.append("\nLength").append(number).append('=').append(seconds(entry)).append('\n');
        }
        return out.append("NumberOfEntries=")
                .append(number)
                .append("\nVersion=2\n")
                .toString();
    }

    private static String xspf(PlaylistFile list) {
        StringBuilder out =
                new StringBuilder(
                        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                                + "<playlist version=\"1\" xmlns=\"http://xspf.org/ns/0/\">\n");
        if (!list.name().isEmpty()) element(out, "  ", "title", list.name());
        out.append("  <trackList>\n");
        for (PlaylistFile.Entry entry : list.entries()) {
            out.append("    <track>\n");
            element(out, "      ", "location", reference(entry.address()));
            if (!entry.title().isEmpty()) element(out, "      ", "title", entry.title());
            if (entry.length() > 0)
                element(out, "      ", "duration", Long.toString(entry.length()));
            out.append("    </track>\n");
        }
        return out.append("  </trackList>\n</playlist>\n").toString();
    }

    private static void element(StringBuilder out, String indent, String name, String text) {
        out.append(indent).append('<').append(name).append('>');
        text.codePoints().forEach(c -> character(out, c));
        out.append("</").append(name).append(">\n");
    }

    private static void character(StringBuilder out, int c) {
        if (c == '<') out.append("&lt;");
        else if (c == '>') out.append("&gt;");
        else if (c == '&') out.append("&amp;");
        // XML does not allow other control characters, not even escaped.
        else if (c >= 32 && (c < 0xd800 || c > 0xdfff) && c != 0xfffe && c != 0xffff)
            out.appendCodePoint(c);
        else out.append(' ');
    }

    /** XSPF wants a URI, so names of files are encoded. */
    private static String reference(String address) {
        if (Protocols.network(address)) return address;
        StringBuilder out = new StringBuilder();
        for (byte b : address.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xff);
            boolean plain =
                    c >= 'a' && c <= 'z'
                            || c >= 'A' && c <= 'Z'
                            || c >= '0' && c <= '9'
                            || "/-._~".indexOf(c) >= 0;
            if (plain) out.append(c);
            else out.append(String.format(Locale.ROOT, "%%%02X", (int) c));
        }
        return out.toString();
    }

    private static String line(String text) {
        return text.replaceAll("[\\r\\n]+", " ");
    }

    private static long seconds(PlaylistFile.Entry entry) {
        return entry.length() > 0 ? (entry.length() + 500) / 1000 : -1;
    }
}
