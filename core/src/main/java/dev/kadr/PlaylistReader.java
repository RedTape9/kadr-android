package dev.kadr;

import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;

import javax.xml.parsers.*;

/** Reads playlists from any source. They are untrusted, so size and content are limited. */
public final class PlaylistReader {
    /** Larger files are not playlists, or not ones anybody can use. */
    public static final int MAX_BYTES = 8 << 20;

    private static final int MAX_ENTRIES = 50_000, MAX_TEXT = 8192;
    private static final Pattern PLS =
            Pattern.compile("(File|Title|Length)(\\d{1,6})\\s*=(.*)", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXTINF =
            Pattern.compile("#EXTINF:\\s*(-?\\d{1,9})?[^,\"]*(?:\"[^\"]*\"[^,\"]*)*,(.*)");

    /** What a text turned out to be. */
    public enum Kind {
        /** One video or station in several pieces or qualities; the player opens it itself. */
        HLS,
        /** Many television or radio channels. */
        CHANNELS,
        /** An ordinary list of videos. */
        PLAYLIST,
        UNKNOWN
    }

    private PlaylistReader() {}

    /** Text in UTF-8, UTF-16 with a mark, or otherwise the usual encoding of old Windows files. */
    public static String text(byte[] data) {
        if (data.length >= 2 && (data[0] & 0xff) == 0xff && (data[1] & 0xff) == 0xfe)
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        if (data.length >= 2 && (data[0] & 0xff) == 0xfe && (data[1] & 0xff) == 0xff)
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16BE);
        try {
            String text =
                    StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            return text.startsWith("\ufeff") ? text.substring(1) : text;
        } catch (CharacterCodingException old) {
            return new String(data, Charset.forName("windows-1252"));
        }
    }

    public static Kind kind(String text) {
        String start = text.substring(0, Math.min(text.length(), 1 << 16)).trim();
        String lower = start.toLowerCase(Locale.ROOT);
        if (lower.contains("#ext-x-")) return Kind.HLS;
        if (lower.startsWith("#extm3u") || lower.contains("#extinf")) {
            boolean channels =
                    lower.contains("tvg-")
                            || lower.contains("group-title=")
                            || lower.contains("#extgrp")
                            || lower.contains("url-tvg");
            return channels ? Kind.CHANNELS : Kind.PLAYLIST;
        }
        if (lower.startsWith("[playlist]")) return Kind.PLAYLIST;
        if (lower.startsWith("<?xml") || lower.startsWith("<playlist"))
            return lower.contains("<playlist") ? Kind.PLAYLIST : Kind.UNKNOWN;
        return Kind.UNKNOWN;
    }

    /**
     * @throws IOException if the text is damaged; the message contains nothing from it
     */
    public static PlaylistFile read(String text) throws IOException {
        String start = text.trim();
        if (start.startsWith("<")) return xspf(start);
        if (start.regionMatches(true, 0, "[playlist]", 0, 10)) return pls(start);
        return m3u(start);
    }

    private static PlaylistFile m3u(String text) {
        String name = "", title = "";
        long length = 0;
        List<PlaylistFile.Entry> entries = new ArrayList<>();
        for (String raw : text.split("[\\r\\n]+")) {
            String line = raw.trim();
            if (line.isEmpty() || entries.size() >= MAX_ENTRIES) continue;
            Matcher info = EXTINF.matcher(line);
            if (info.matches()) {
                title = shorten(info.group(2));
                length = info.group(1) == null ? 0 : seconds(info.group(1));
            } else if (line.startsWith("#PLAYLIST:")) name = shorten(line.substring(10));
            else if (!line.startsWith("#")) {
                if (line.length() <= MAX_TEXT)
                    entries.add(new PlaylistFile.Entry(line, title, length));
                title = "";
                length = 0;
            }
        }
        return new PlaylistFile(name, entries);
    }

    private static PlaylistFile pls(String text) {
        TreeMap<Integer, String[]> rows = new TreeMap<>();
        for (String line : text.split("[\\r\\n]+")) {
            Matcher parts = PLS.matcher(line.trim());
            if (!parts.matches() || rows.size() >= MAX_ENTRIES) continue;
            String[] row =
                    rows.computeIfAbsent(
                            Integer.valueOf(parts.group(2)), number -> new String[] {"", "", ""});
            char key = Character.toUpperCase(parts.group(1).charAt(0));
            row[key == 'F' ? 0 : key == 'T' ? 1 : 2] = parts.group(3).trim();
        }
        List<PlaylistFile.Entry> entries = new ArrayList<>();
        for (String[] row : rows.values())
            if (!row[0].isEmpty() && row[0].length() <= MAX_TEXT)
                entries.add(new PlaylistFile.Entry(row[0], shorten(row[1]), seconds(row[2])));
        return new PlaylistFile("", entries);
    }

    private static PlaylistFile xspf(String text) throws IOException {
        // The easiest way to be safe from entities on every parser is not to accept any.
        if (Pattern.compile("<!\\s*(DOCTYPE|ENTITY)", Pattern.CASE_INSENSITIVE).matcher(text).find())
            throw new IOException("Document type is not allowed");
        Tracks tracks = new Tracks();
        try {
            SAXParserFactory.newInstance()
                    .newSAXParser()
                    .parse(new InputSource(new StringReader(text)), tracks);
        } catch (SAXException | ParserConfigurationException damaged) {
            throw new IOException("Damaged playlist");
        }
        return new PlaylistFile(shorten(tracks.name), tracks.entries);
    }

    private static final class Tracks extends DefaultHandler {
        final List<PlaylistFile.Entry> entries = new ArrayList<>();
        private final StringBuilder text = new StringBuilder();
        private String name = "", location = "", title = "", length = "";
        private boolean track;

        private static String local(String name) {
            return name.substring(name.indexOf(':') + 1);
        }

        @Override
        public void startElement(String uri, String local, String qualified, Attributes values) {
            text.setLength(0);
            if (!local(qualified).equals("track")) return;
            track = true;
            location = title = length = "";
        }

        @Override
        public void characters(char[] data, int start, int count) {
            if (text.length() <= MAX_TEXT) text.append(data, start, count);
        }

        @Override
        public void endElement(String uri, String local, String qualified) {
            String value = text.toString().trim();
            switch (local(qualified)) {
                case "location" -> {
                    if (track && location.isEmpty()) location = value;
                }
                case "title" -> {
                    if (track) title = value;
                    else name = value;
                }
                case "duration" -> length = value;
                case "track" -> {
                    track = false;
                    if (!location.isEmpty()
                            && location.length() <= MAX_TEXT
                            && entries.size() < MAX_ENTRIES)
                        entries.add(
                                new PlaylistFile.Entry(location, shorten(title), number(length)));
                }
                default -> {}
            }
            text.setLength(0);
        }

        @Override
        public InputSource resolveEntity(String publicId, String systemId) {
            return new InputSource(new StringReader(""));
        }

        @Override
        public void fatalError(SAXParseException damaged) throws SAXException {
            throw damaged;
        }
    }

    private static long number(String text) {
        try {
            return Math.max(0, Long.parseLong(text.trim()));
        } catch (NumberFormatException missing) {
            return 0;
        }
    }

    private static long seconds(String text) {
        return Math.min(number(text), Integer.MAX_VALUE) * 1000;
    }

    private static String shorten(String text) {
        String clean = text.replaceAll("\\p{Cntrl}", " ").trim();
        return clean.length() > 500 ? clean.substring(0, 500) : clean;
    }
}
