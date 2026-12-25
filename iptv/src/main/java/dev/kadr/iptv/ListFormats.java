package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.*;
import java.util.*;

/**
 * Recognizes the format of a list by its first characters, because names and content types are
 * often wrong. All formats end up as entries of an M3U list, so they are interpreted in one place.
 */
final class ListFormats {
    private static final int START = 1024;
    private static final int LONGEST = 2048;

    private ListFormats() {}

    /**
     * @param base address of the list, to complete relative ones, or empty
     * @return number of damaged or refused entries
     */
    static int read(InputStream list, String base, M3uReader.Handler handler) throws IOException {
        InputStream in = new BufferedInputStream(list, 1 << 16);
        in.mark(START);
        byte[] bytes = new byte[START / 2];
        int length = 0;
        for (int b; length < bytes.length && (b = in.read()) >= 0; ) bytes[length++] = (byte) b;
        in.reset();
        String start =
                new String(bytes, 0, length, "UTF-8")
                        .replace("\ufeff", "")
                        .trim()
                        .toLowerCase(Locale.ROOT);
        Collector to = new Collector(base, handler);
        if (start.startsWith("[playlist]")) return to.end(pls(new TextLines(in), to));
        if (start.startsWith("<")) return to.end(new XmlList(new XmlReader(in), to).read());
        if (start.startsWith("{") || start.startsWith("[")) return to.end(JsonList.read(in, to));
        if (start.startsWith("#name") || start.startsWith("#service"))
            return to.end(bouquet(new TextLines(in), to));
        return new M3uReader(in, base, handler).read();
    }

    /** Checks entries and passes them on. */
    static final class Collector {
        private final String base;
        final M3uReader.Handler handler;
        private int entries, skipped;

        Collector(String base, M3uReader.Handler handler) {
            this.base = base;
            this.handler = handler;
        }

        /**
         * @param seconds length, or -1
         * @param attributes as in an M3U list
         */
        void add(
                String title,
                String address,
                double seconds,
                Map<String, String> attributes,
                Map<String, String> headers)
                throws IOException {
            String complete = ListAddress.complete(address.trim(), base);
            if (complete == null) {
                skipped++;
                return;
            }
            entries++;
            Map<String, String> known = new HashMap<>();
            attributes.forEach(
                    (name, value) -> {
                        if (!value.isEmpty() && value.length() <= LONGEST) known.put(name, value);
                    });
            handler.entry(
                    new M3uReader.Entry(
                            title.trim(), seconds, known, "", headers, Map.of(), complete));
        }

        void skip() {
            skipped++;
        }

        private int end(int damaged) throws IOException {
            if (entries == 0) throw new IptvException(Reason.EMPTY);
            return skipped + damaged;
        }
    }

    /** Fields such as File1 and Title1, in any order as long as entries stay together. */
    private static int pls(TextLines lines, Collector to) throws IOException {
        String number = "";
        Map<String, String> fields = new HashMap<>();
        for (String line = lines.next(); line != null; line = lines.next()) {
            int equals = line.indexOf('=');
            if (equals < 1) continue;
            String name = line.substring(0, equals).trim().toLowerCase(Locale.ROOT);
            String field = name.replaceFirst("\\d+$", "");
            if (!Set.of("file", "title", "length").contains(field)) continue;
            String index = name.substring(field.length());
            if (!index.equals(number)) {
                pls(fields, to);
                number = index;
            }
            fields.put(field, line.substring(equals + 1).trim());
        }
        pls(fields, to);
        return lines.dropped();
    }

    private static void pls(Map<String, String> fields, Collector to) throws IOException {
        if (!fields.isEmpty())
            to.add(
                    fields.getOrDefault("title", ""),
                    fields.getOrDefault("file", ""),
                    seconds(fields.getOrDefault("length", "")),
                    Map.of(),
                    Map.of());
        fields.clear();
    }

    static double seconds(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException none) {
            return -1;
        }
    }

    /**
     * A bouquet copied from an Enigma2 box. Without the box only services that name an address
     * can be played.
     */
    private static int bouquet(TextLines lines, Collector to) throws IOException {
        String group = "";
        EnigmaService service = null;
        for (String line = lines.next(); line != null; line = lines.next()) {
            int space = line.indexOf(' ');
            String value = space < 0 ? "" : line.substring(space + 1).trim();
            if (line.startsWith("#NAME")) group = value;
            else if (line.startsWith("#SERVICE")) {
                bouquet(service, "", group, to);
                service = EnigmaService.parse(value);
            } else if (line.startsWith("#DESCRIPTION")) {
                bouquet(service, value, group, to);
                service = null;
            }
        }
        bouquet(service, "", group, to);
        return lines.dropped();
    }

    private static void bouquet(EnigmaService service, String name, String group, Collector to)
            throws IOException {
        if (service == null || service.marker()) return;
        String title = name.isEmpty() ? service.name() : name;
        to.add(title, service.address(), -1, Map.of("group-title", group), Map.of());
    }
}
