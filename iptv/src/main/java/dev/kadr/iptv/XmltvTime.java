package dev.kadr.iptv;

import java.time.*;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads times such as "20261025023000 +0100". Digits at the end may be missing, and the zone may
 * be an offset, a name such as "Europe/Berlin" or "CET", or missing as well.
 */
final class XmltvTime {
    static final long INVALID = Long.MIN_VALUE;
    private final ZoneId fallback;
    private final Map<String, ZoneId> zones = new HashMap<>();

    /**
     * @param fallback for times without a zone
     */
    XmltvTime(ZoneId fallback) {
        this.fallback = fallback;
    }

    /** Milliseconds since 1970, or {@link #INVALID}. */
    long parse(String text) {
        int digits = 0;
        while (digits < text.length() && digits < 14 && digit(text, digits)) digits++;
        if (digits < 8) return INVALID;
        String zone = text.substring(digits).trim();
        try {
            LocalDateTime time =
                    LocalDateTime.of(
                            number(text, 0, 4, digits),
                            number(text, 4, 2, digits),
                            number(text, 6, 2, digits),
                            number(text, 8, 2, digits),
                            number(text, 10, 2, digits),
                            number(text, 12, 2, digits));
            return time.atZone(zone(zone)).toInstant().toEpochMilli();
        } catch (DateTimeException invalid) {
            return INVALID;
        }
    }

    private static boolean digit(String text, int at) {
        return text.charAt(at) >= '0' && text.charAt(at) <= '9';
    }

    private static int number(String text, int from, int length, int digits) {
        int result = 0;
        for (int i = from; i < from + length && from + length <= digits; i++)
            result = result * 10 + text.charAt(i) - '0';
        return result;
    }

    private ZoneId zone(String name) {
        if (name.isEmpty()) return fallback;
        ZoneId known = zones.get(name);
        if (known != null) return known;
        ZoneId zone = find(name);
        if (zones.size() < 1000) zones.put(name, zone);
        return zone;
    }

    private ZoneId find(String name) {
        try {
            if (name.matches("[+-]\\d{1,2}")) return ZoneOffset.ofHours(Integer.parseInt(name));
            // CET and the like name a fixed offset; summer time is called CEST.
            return switch (name) {
                case "Z", "UTC", "GMT", "WET" -> ZoneOffset.UTC;
                case "CET", "BST", "MEZ", "WEST" -> ZoneOffset.ofHours(1);
                case "CEST", "MESZ", "EET" -> ZoneOffset.ofHours(2);
                case "EEST", "MSK" -> ZoneOffset.ofHours(3);
                case "EST", "CDT" -> ZoneOffset.ofHours(-5);
                case "EDT" -> ZoneOffset.ofHours(-4);
                case "CST", "MDT" -> ZoneOffset.ofHours(-6);
                case "MST", "PDT" -> ZoneOffset.ofHours(-7);
                case "PST" -> ZoneOffset.ofHours(-8);
                default -> ZoneId.of(name);
            };
        } catch (DateTimeException unknown) {
            return fallback;
        }
    }
}
