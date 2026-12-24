package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.util.*;
import java.util.regex.Pattern;

/** Reads a channel list line by line. Knows the notation but not what the attributes mean. */
final class M3uReader {
    /**
     * @param title may be empty
     * @param seconds as given, usually -1 for channels
     * @param attributes with names in lower case
     */
    record Entry(
            String title,
            double seconds,
            Map<String, String> attributes,
            String group,
            Map<String, String> headers,
            Map<String, String> options,
            String address) {}

    interface Handler {
        /** Attributes of the list itself; may be called several times. */
        void header(Map<String, String> attributes) throws IOException;

        void entry(Entry entry) throws IOException;
    }

    private static final Pattern STREAM =
            Pattern.compile(
                    "#EXT-X-(TARGETDURATION|STREAM-INF|MEDIA-SEQUENCE|PLAYLIST-TYPE|MEDIA|KEY|MAP"
                            + "|I-FRAME-STREAM-INF|INDEPENDENT-SEGMENTS)\\b.*");
    private static final Set<String> SCHEMES =
            Set.of(
                    "http", "https", "rtsp", "rtsps", "rtmp", "rtmps", "rtmpt", "rtmpe", "rtp",
                    "udp", "mms", "mmsh", "mmst", "srt", "rist");
    private static final Pattern ABSOLUTE = Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]*):.*");
    private static final int LONGEST_ADDRESS = 8192;
    private static final int LONGEST_VALUE = 2048;
    private static final long PATIENCE = 1 << 20;

    private final TextLines lines;
    private final String base;
    private final Handler handler;
    private Map<String, String> attributes;
    private String title;
    private double seconds;
    private String group = "";
    private final Map<String, String> headers = new LinkedHashMap<>();
    private final Map<String, String> options = new LinkedHashMap<>();
    private boolean recognized;
    private int entries;
    private int skipped;

    /**
     * @param base address of the list, to complete relative ones, or empty
     */
    M3uReader(InputStream in, String base, Handler handler) {
        lines = new TextLines(in);
        this.base = base;
        this.handler = handler;
    }

    /**
     * @return number of damaged or refused entries
     */
    int read() throws IOException {
        for (String line = lines.next(); line != null; line = lines.next()) {
            if (line.startsWith("#")) tag(line);
            else address(line);
            if (!recognized && entries == 0 && lines.count() > PATIENCE)
                throw new IptvException(Reason.WRONG_FORMAT);
        }
        if (attributes != null) skipped++;
        if (entries == 0) throw new IptvException(recognized ? Reason.EMPTY : Reason.WRONG_FORMAT);
        return skipped + lines.dropped();
    }

    private void tag(String line) throws IOException {
        String value = line.substring(line.indexOf(':') + 1).trim();
        if (starts(line, "#EXTINF:")) {
            if (attributes != null) skipped++;
            recognized = true;
            info(value);
        } else if (starts(line, "#EXTM3U")) {
            recognized = true;
            handler.header(attributes(line, 7, new int[1]));
        } else if (starts(line, "#EXTGRP:")) group = value;
        else if (starts(line, "#EXTVLCOPT:")) option(value);
        else if (starts(line, "#KODIPROP:")) property(value);
        else if (entries == 0 && STREAM.matcher(line).matches())
            throw new IptvException(Reason.SINGLE_STREAM);
    }

    private static boolean starts(String line, String tag) {
        return line.regionMatches(true, 0, tag, 0, tag.length());
    }

    private void info(String text) {
        int at = 0;
        while (at < text.length() && "+-.0123456789".indexOf(text.charAt(at)) >= 0) at++;
        try {
            seconds = Double.parseDouble(text.substring(0, at));
        } catch (NumberFormatException damaged) {
            seconds = -1;
        }
        int[] end = new int[1];
        attributes = attributes(text, at, end);
        title = end[0] < text.length() ? text.substring(end[0] + 1).trim() : "";
    }

    /**
     * Reads name="value" pairs up to the first comma outside of quotes.
     *
     * @param end receives the position of that comma, or the length of the text
     */
    private static Map<String, String> attributes(String text, int at, int[] end) {
        Map<String, String> result = new HashMap<>();
        int length = text.length();
        while (at < length && text.charAt(at) != ',') {
            int start = at;
            while (at < length && !separates(text.charAt(at)) && text.charAt(at) != '=') at++;
            if (at == length || text.charAt(at) != '=') {
                if (at == start) at++;
                continue;
            }
            String name = text.substring(start, at++).toLowerCase(Locale.ROOT);
            int from = at;
            char quote = at < length ? text.charAt(at) : ' ';
            if (quote == '"' || quote == '\'') {
                from = ++at;
                while (at < length && !(text.charAt(at) == quote && closes(text, at))) at++;
            } else while (at < length && !separates(text.charAt(at))) at++;
            String value = text.substring(from, at);
            if (quote == '"' || quote == '\'') at++;
            if (value.length() <= LONGEST_VALUE) result.put(name, value.trim());
        }
        end[0] = Math.min(at, length);
        return result;
    }

    private static boolean separates(char c) {
        return c == ' ' || c == '\t' || c == ',';
    }

    /** Values may contain quotes themselves, so the end is where another attribute can follow. */
    private static boolean closes(String text, int at) {
        int next = at + 1;
        while (next < text.length() && text.charAt(next) <= ' ') next++;
        if (next == text.length() || text.charAt(next) == ',') return true;
        if (next == at + 1) return false;
        while (next < text.length() && !separates(text.charAt(next)) && text.charAt(next) != '"')
            if (text.charAt(next++) == '=') return true;
        return false;
    }

    private void option(String text) {
        int at = text.indexOf('=');
        if (at < 1) return;
        String name = text.substring(0, at).trim().toLowerCase(Locale.ROOT);
        String value = unquote(text.substring(at + 1).trim());
        switch (name) {
            case "http-user-agent" -> header("User-Agent", value);
            case "http-referrer", "http-referer" -> header("Referer", value);
            case "http-cookie", "http-cookies" -> header("Cookie", value);
            case "http-origin" -> header("Origin", value);
            default -> {
                if (Stream.OPTIONS.contains(name)) options.put(name, value);
            }
        }
    }

    private static String unquote(String value) {
        boolean quoted = value.length() > 1 && value.startsWith("\"") && value.endsWith("\"");
        return quoted ? value.substring(1, value.length() - 1) : value;
    }

    private void property(String text) throws IOException {
        int at = text.indexOf('=');
        if (at > 0 && text.substring(0, at).trim().toLowerCase(Locale.ROOT).endsWith("_headers"))
            headers(text.substring(at + 1).trim());
    }

    /** Headers written like a query, as after the pipe of an address. */
    private void headers(String text) throws IOException {
        for (String pair : text.split("&")) {
            int at = pair.indexOf('=');
            if (at < 1) continue;
            String name = decode(pair.substring(0, at)).trim();
            header(
                    name.equalsIgnoreCase("Referrer") ? "Referer" : name,
                    unquote(decode(pair.substring(at + 1)).trim()));
        }
    }

    private static String decode(String text) throws IOException {
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (IllegalArgumentException notEncoded) {
            return text;
        }
    }

    private void header(String name, String value) {
        boolean valid = name.matches("[A-Za-z0-9-]{1,64}") && value.length() <= LONGEST_VALUE;
        if (!valid || value.isEmpty()) return;
        headers.keySet().removeIf(name::equalsIgnoreCase);
        headers.put(name, Names.line(value));
    }

    private void address(String line) throws IOException {
        int pipe = line.indexOf('|');
        if (pipe > 0) headers(line.substring(pipe + 1).trim());
        String address = complete(pipe > 0 ? line.substring(0, pipe).trim() : line);
        if (address == null) skipped++;
        else {
            entries++;
            handler.entry(
                    new Entry(
                            attributes == null ? "" : title,
                            attributes == null ? -1 : seconds,
                            attributes == null ? Map.of() : attributes,
                            group,
                            headers.isEmpty() ? Map.of() : new LinkedHashMap<>(headers),
                            options.isEmpty() ? Map.of() : new LinkedHashMap<>(options),
                            address));
        }
        attributes = null;
        group = "";
        headers.clear();
        options.clear();
    }

    /** Refuses everything that is not a network address, such as local files. */
    private String complete(String address) {
        if (address.length() > LONGEST_ADDRESS) return null;
        var scheme = ABSOLUTE.matcher(address);
        if (scheme.matches())
            return SCHEMES.contains(scheme.group(1).toLowerCase(Locale.ROOT))
                            && address.startsWith("//", scheme.end(1) + 1)
                            && address.length() > scheme.end(1) + 3
                    ? address
                    : null;
        // Without information line this is more likely some other text than an address.
        if (base.isEmpty() || attributes == null) return null;
        try {
            return URI.create(base).resolve(address.replace(" ", "%20")).toString();
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }
}
