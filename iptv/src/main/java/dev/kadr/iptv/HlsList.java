package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.net.URL;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A playlist for HTTP Live Streaming: either variants of a broadcast to choose from, or its
 * segments. Encryption is only accepted where the list itself hands out the key as an ordinary
 * file; everything that needs a licensed player is refused.
 *
 * @param seconds length of the longest segment
 * @param complete whether nothing will be added
 */
record HlsList(List<Variant> variants, List<Segment> segments, int seconds, boolean complete) {
    /**
     * @param height lines of the picture, or 0 if unknown
     * @param separate whether its sound has a playlist of its own
     */
    record Variant(String address, int height, long bandwidth, boolean separate) {}

    /** A part of a file, or all of it if the length is 0. */
    record Part(String address, long from, long length) {}

    /**
     * @param iv start value, or null to use the number of the segment
     */
    record Key(String address, byte[] iv) {}

    /**
     * @param key null if it is not encrypted
     * @param header has to come before the first segment that names it, or null
     */
    record Segment(long number, Part part, Key key, Part header) {}

    private static final int MOST = 50_000;
    private static final Pattern ATTRIBUTE =
            Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,\"]*)(?:,|$)");

    /**
     * @param address where the list was found
     */
    static HlsList read(TextLines lines, String address) throws IOException {
        Reader reader = new Reader(Http.parse(null, address));
        for (String line; (line = lines.next()) != null; ) reader.line(line);
        return reader.result();
    }

    /** The best variant with sound that has at most so many lines; 0 for any. */
    Variant choose(int limit) throws IptvException {
        Variant best = null, smallest = null;
        for (Variant each : variants) {
            if (each.separate()) continue;
            if (smallest == null || each.bandwidth() < smallest.bandwidth()) smallest = each;
            boolean allowed = limit == 0 || each.height() <= limit;
            if (allowed && (best == null || each.bandwidth() > best.bandwidth())) best = each;
        }
        if (smallest == null) throw new IptvException(Reason.SEPARATE_SOUND);
        return best == null ? smallest : best;
    }

    private static final class Reader {
        private final URL base;
        private final List<Variant> variants = new ArrayList<>();
        private final List<Segment> segments = new ArrayList<>();
        private final Set<String> separate = new HashSet<>();
        private final List<String> wanted = new ArrayList<>();
        private Map<String, String> variant;
        private Key key;
        private Part header;
        private String range;
        private long number, reached;
        private String last = "";
        private int seconds = 5;
        private boolean complete;

        Reader(URL base) {
            this.base = base;
        }

        void line(String line) throws IptvException {
            int colon = line.indexOf(':');
            String value = colon < 0 ? "" : line.substring(colon + 1).trim();
            switch (colon < 0 ? line : line.substring(0, colon)) {
                case "#EXT-X-STREAM-INF" -> variant = attributes(value);
                case "#EXT-X-MEDIA" -> sound(attributes(value));
                case "#EXT-X-TARGETDURATION" -> seconds = (int) number(value, 1, 60, 5);
                case "#EXT-X-MEDIA-SEQUENCE" -> number = number(value, 0, Long.MAX_VALUE / 2, 0);
                case "#EXT-X-KEY" -> key = key(attributes(value));
                case "#EXT-X-MAP" -> {
                    Map<String, String> found = attributes(value);
                    header = part(found.getOrDefault("URI", ""), found.get("BYTERANGE"));
                }
                case "#EXT-X-BYTERANGE" -> range = value;
                case "#EXT-X-ENDLIST" -> complete = true;
                default -> {
                    if (!line.startsWith("#")) address(line);
                }
            }
        }

        private void sound(Map<String, String> media) {
            if ("AUDIO".equals(media.get("TYPE")) && media.containsKey("URI"))
                separate.add(media.get("GROUP-ID"));
        }

        private void address(String line) throws IptvException {
            if (variants.size() + segments.size() >= MOST) throw new IptvException(Reason.TOO_LARGE);
            if (variant != null) {
                String[] size = variant.getOrDefault("RESOLUTION", "").split("x");
                variants.add(
                        new Variant(
                                Http.parse(base, line).toString(),
                                size.length < 2 ? 0 : (int) number(size[1], 0, 100_000, 0),
                                number(variant.get("BANDWIDTH"), 0, Long.MAX_VALUE, 0),
                                false));
                wanted.add(variant.get("AUDIO"));
                variant = null;
                return;
            }
            segments.add(new Segment(number++, part(line, range), key, header));
            range = null;
        }

        private Part part(String address, String range) throws IptvException {
            String found = Http.parse(base, address).toString();
            if (range == null) return new Part(found, 0, 0);
            String[] parts = range.split("@");
            long length = number(parts[0], 1, Long.MAX_VALUE / 4, 0);
            // Without a start it follows the part before.
            long from =
                    parts.length > 1
                            ? number(parts[1], 0, Long.MAX_VALUE / 4, 0)
                            : found.equals(last) ? reached : 0;
            last = found;
            reached = from + length;
            return new Part(found, from, length);
        }

        private Key key(Map<String, String> found) throws IptvException {
            String method = found.getOrDefault("METHOD", "");
            if (method.equals("NONE")) return null;
            boolean open = found.getOrDefault("KEYFORMAT", "identity").equals("identity");
            if (!method.equals("AES-128") || !open) throw new IptvException(Reason.PROTECTED);
            String start = found.get("IV");
            return new Key(
                    Http.parse(base, found.getOrDefault("URI", "")).toString(),
                    start == null ? null : start(start));
        }

        private static byte[] start(String text) throws IptvException {
            if (!text.matches("0[xX][0-9a-fA-F]{1,32}")) throw new IptvException(Reason.DAMAGED);
            byte[] digits = new java.math.BigInteger(text.substring(2), 16).toByteArray();
            byte[] result = new byte[16];
            for (int i = 1; i <= Math.min(16, digits.length); i++)
                result[16 - i] = digits[digits.length - i];
            return result;
        }

        private static long number(String text, long least, long most, long fallback) {
            try {
                return Math.max(least, Math.min(most, Long.parseLong(text.trim())));
            } catch (NumberFormatException | NullPointerException damaged) {
                return fallback;
            }
        }

        private static Map<String, String> attributes(String text) {
            Map<String, String> result = new HashMap<>();
            Matcher found = ATTRIBUTE.matcher(text);
            while (found.find()) {
                String value = found.group(2);
                boolean quoted = value.startsWith("\"");
                result.put(
                        found.group(1),
                        quoted ? value.substring(1, value.length() - 1) : value.trim());
            }
            return result;
        }

        HlsList result() {
            List<Variant> checked = new ArrayList<>();
            for (int i = 0; i < variants.size(); i++) {
                Variant each = variants.get(i);
                checked.add(
                        new Variant(
                                each.address(),
                                each.height(),
                                each.bandwidth(),
                                separate.contains(wanted.get(i))));
            }
            return new HlsList(checked, segments, seconds, complete);
        }
    }
}
