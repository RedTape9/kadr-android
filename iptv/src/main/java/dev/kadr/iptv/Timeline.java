package dev.kadr.iptv;

import java.time.*;
import java.util.*;

/** Arranges programmes for a guide and knows the days they belong to. */
public final class Timeline {
    private static final long HOUR = 3_600_000;

    private Timeline() {}

    /**
     * Covers a period completely. Guides overlap or leave gaps; short pieces of a gap allow
     * moving through it.
     *
     * @param programmes in the order of their start
     */
    public static List<Slot> slots(List<Programme> programmes, long from, long to) {
        List<Slot> result = new ArrayList<>();
        long reached = Long.MIN_VALUE;
        for (Programme programme : programmes) {
            if (programme.stop() <= from || programme.start() >= to) continue;
            long start = Math.max(reached, programme.start());
            if (programme.stop() <= start) continue;
            gap(result, Math.max(from, reached), start);
            result.add(new Slot(start, programme.stop(), programme));
            reached = programme.stop();
        }
        gap(result, Math.max(from, reached), to);
        return result;
    }

    private static void gap(List<Slot> to, long from, long until) {
        for (long start = from; start < until; ) {
            long stop = Math.min(until, (Math.floorDiv(start, 3 * HOUR) + 1) * 3 * HOUR);
            to.add(new Slot(start, stop, null));
            start = stop;
        }
    }

    /** Index of the slot at that moment, or of the nearest one; -1 if there is none. */
    public static int at(List<Slot> slots, long time) {
        for (int i = 0; i < slots.size(); i++) if (time < slots.get(i).stop()) return i;
        return slots.size() - 1;
    }

    /** Midnight at the start of the day that is so many days after the given moment. */
    public static long day(long time, int offset, ZoneId zone) {
        return date(time, zone).plusDays(offset).atStartOfDay(zone).toInstant().toEpochMilli();
    }

    /** A time of the clock on the same day. */
    public static long clock(long time, int hour, int minute, ZoneId zone) {
        return date(time, zone).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli();
    }

    private static LocalDate date(long time, ZoneId zone) {
        return Instant.ofEpochMilli(time).atZone(zone).toLocalDate();
    }
}
