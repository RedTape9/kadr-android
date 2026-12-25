package dev.kadr.iptv;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the address of a channel into that of a past programme. Times are in milliseconds since
 * 1970.
 */
public final class CatchupAddress {
    private static final Pattern PLACEHOLDER =
            Pattern.compile("\\$?\\{([^{}:|]{1,40})(?::([^{}|]{1,40}))?\\}");
    private static final Pattern TEMPLATE =
            Pattern.compile("\\$?\\{(\\((?:b|e)\\))([^{}|]{1,40})(\\|UTC)?\\}");
    private static final Pattern FILE =
            Pattern.compile("(https?://[^/]+/[^?]+)/([^/?]+)(\\?.*)?", Pattern.CASE_INSENSITIVE);
    private static final Pattern ACCOUNT =
            Pattern.compile(
                    "(https?://[^/]+(?:/[^/?]+)*?)/(?:live/)?([^/?]+)/([^/?]+)/([^/?.]+)(\\.\\w+)?",
                    Pattern.CASE_INSENSITIVE);
    private static final String SHIFT = "utc={utc}&lutc={lutc}";

    private CatchupAddress() {}

    /** How exactly a start can be chosen, in milliseconds. */
    public static long precision(Catchup catchup) {
        return catchup.mode().equals("xc") ? 60_000 : 1000;
    }

    /**
     * @param live address of the channel, ready to be played
     * @param start of the part to play, which may be later than the start of the programme
     * @param stop of the programme, which may still be running
     * @param zone of the clock the server uses
     * @return null if the provider's way is unknown or does not fit the address
     */
    public static String of(
            Catchup catchup, String live, long start, long stop, long now, ZoneId zone) {
        Period period = new Period(start / 1000, stop / 1000, now / 1000, zone);
        String source = catchup.source();
        String result =
                switch (catchup.mode()) {
                    case "append" -> source.isEmpty() ? shift(live) : append(live, source);
                    case "shift", "timeshift" -> source.isEmpty() ? shift(live) : replace(source, live);
                    case "flussonic", "fs", "flussonic-hls" -> flussonic(live, period, false);
                    case "flussonic-ts" -> flussonic(live, period, true);
                    case "xc" -> xtream(live, period);
                    case "default" -> source.isEmpty() ? shift(live) : source;
                    default -> source.isEmpty() ? null : source;
                };
        if (result == null) return null;
        String filled = period.fill(result);
        // The template comes from a stranger's list.
        return filled.matches("(?i)(https?|rtsp|rtmp)://.+") ? filled : null;
    }

    /** Some lists write the parameters only, others the whole address. */
    private static String replace(String source, String live) {
        return source.contains("://") ? source : append(live, source);
    }

    private static String shift(String live) {
        return append(live, "?" + SHIFT);
    }

    private static String append(String live, String source) {
        boolean second = source.startsWith("?") && live.contains("?");
        return live + (second ? "&" + source.substring(1) : source);
    }

    private static String flussonic(String live, Period period, boolean stream) {
        Matcher parts = FILE.matcher(live);
        if (!parts.matches()) return null;
        String file = parts.group(2);
        String query = parts.group(3) == null ? "" : parts.group(3);
        String folder = parts.group(1) + "/";
        boolean list = file.toLowerCase(Locale.ROOT).endsWith(".m3u8");
        if (stream || !list) return folder + "timeshift_abs-" + period.start + ".ts" + query;
        String name = file.substring(0, file.length() - 5);
        // Without its end known, the archive goes over into the running broadcast.
        String part =
                period.stop > period.now
                        ? "timeshift_abs-" + period.start
                        : period.start + "-" + (period.stop - period.start);
        return folder + name + "-" + part + ".m3u8" + query;
    }

    private static String xtream(String live, Period period) {
        Matcher parts = ACCOUNT.matcher(live);
        if (!parts.matches()) return null;
        String extension = parts.group(5) == null ? ".ts" : parts.group(5);
        long minutes = Math.max(1, (period.stop - period.start + 59) / 60);
        return parts.group(1)
                + "/timeshift/"
                + parts.group(2)
                + "/"
                + parts.group(3)
                + "/"
                + minutes
                + "/"
                + period.format(period.start, "yyyy-MM-dd:HH-mm", period.zone)
                + "/"
                + parts.group(4)
                + extension;
    }

    /** All in seconds. */
    private record Period(long start, long stop, long now, ZoneId zone) {
        String fill(String template) {
            // Patterns like (b)HH:mm contain colons, which separate the format elsewhere.
            return each(PLACEHOLDER, each(TEMPLATE, template, this::pattern), this::value);
        }

        private interface Value {
            /** Null leaves the text as it is. */
            String of(Matcher found);
        }

        private static String each(Pattern pattern, String text, Value value) {
            Matcher found = pattern.matcher(text);
            // StringBuffer because Android 8 has no other variant.
            StringBuffer result = new StringBuffer();
            while (found.find()) {
                String by = value.of(found);
                found.appendReplacement(
                        result, Matcher.quoteReplacement(by == null ? found.group() : by));
            }
            return found.appendTail(result).toString();
        }

        private String pattern(Matcher found) {
            long time = found.group(1).equals("(b)") ? start : stop;
            try {
                return format(
                        time, found.group(2), found.group(3) == null ? zone : ZoneOffset.UTC);
            } catch (IllegalArgumentException | DateTimeException invalid) {
                return null;
            }
        }

        private String value(Matcher found) {
            String format = found.group(2);
            return switch (found.group(1)) {
                case "start", "utc" -> time(start, format);
                case "end", "utcend" -> time(stop, format);
                case "lutc", "now", "timestamp" -> time(now, format);
                case "duration" -> divided(stop - start, format);
                case "offset" -> divided(now - start, format);
                case "Y", "m", "d", "H", "M", "S" -> letters(start, found.group(1));
                default -> null;
            };
        }

        private String time(long time, String format) {
            return format == null ? "" + time : letters(time, format);
        }

        private static String divided(long seconds, String by) {
            if (by == null) return "" + seconds;
            return by.matches("[1-9]\\d{0,5}") ? "" + seconds / Integer.parseInt(by) : null;
        }

        /** The notation of the C library without its percent signs. */
        private String letters(long time, String format) {
            StringBuilder result = new StringBuilder();
            for (char c : format.toCharArray())
                switch (c) {
                    case 'Y' -> result.append(format(time, "yyyy", zone));
                    case 'm' -> result.append(format(time, "MM", zone));
                    case 'd' -> result.append(format(time, "dd", zone));
                    case 'H' -> result.append(format(time, "HH", zone));
                    case 'M' -> result.append(format(time, "mm", zone));
                    case 'S' -> result.append(format(time, "ss", zone));
                    default -> result.append(c);
                }
            return result.toString();
        }

        private static String format(long time, String pattern, ZoneId zone) {
            return DateTimeFormatter.ofPattern(pattern, Locale.ROOT)
                    .withZone(zone)
                    .format(Instant.ofEpochSecond(time));
        }
    }
}
