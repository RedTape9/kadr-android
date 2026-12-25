package dev.kadr.iptv;

import static org.junit.Assert.*;

import org.junit.Test;

import java.time.*;
import java.util.*;

public class TimelineTest {
    private static final long HOUR = 3_600_000;
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private static Programme programme(String title, double from, double to) {
        return new Programme(
                "c", (long) (from * HOUR), (long) (to * HOUR), title, "", "", "", "", "");
    }

    private static List<String> text(List<Slot> slots) {
        List<String> result = new ArrayList<>();
        for (Slot slot : slots)
            result.add(
                    (slot.empty() ? "-" : slot.programme().title())
                            + " "
                            + slot.start() / (double) HOUR
                            + "-"
                            + slot.stop() / (double) HOUR);
        return result;
    }

    @Test
    public void slotsCoverTheWholePeriodWithoutOverlap() {
        List<Slot> slots =
                Timeline.slots(
                        List.of(
                                programme("a", 0, 5),
                                programme("b", 4.5, 6),
                                programme("inside", 5, 5.5),
                                programme("c", 7, 8)),
                        4 * HOUR,
                        10 * HOUR);
        assertEquals(
                List.of("a 0.0-5.0", "b 5.0-6.0", "- 6.0-7.0", "c 7.0-8.0", "- 8.0-9.0", "- 9.0-10.0"),
                text(slots));
        assertEquals("The programme itself is not cut", 4.5 * HOUR, slots.get(1).programme().start(), 0);
    }

    @Test
    public void longGapsAreCutAtFullSteps() {
        assertEquals(
                List.of("- 1.5-3.0", "- 3.0-6.0", "- 6.0-7.0"),
                text(Timeline.slots(List.of(), (long) (1.5 * HOUR), 7 * HOUR)));
    }

    @Test
    public void findsTheSlotOfAMoment() {
        List<Slot> slots = Timeline.slots(List.of(programme("a", 1, 2)), 0, 3 * HOUR);
        assertEquals(1, Timeline.at(slots, HOUR));
        assertEquals(2, Timeline.at(slots, 2 * HOUR));
        assertEquals(0, Timeline.at(slots, -5));
        assertEquals(2, Timeline.at(slots, 9 * HOUR));
        assertEquals(-1, Timeline.at(List.of(), 1));
    }

    @Test
    public void daysFollowTheClockAlsoWhenItChanges() {
        // The clock goes back on 25 October 2026, so that day has 25 hours.
        long noon = Instant.parse("2026-10-25T11:00:00Z").toEpochMilli();
        long day = Timeline.day(noon, 0, BERLIN);
        assertEquals(Instant.parse("2026-10-24T22:00:00Z").toEpochMilli(), day);
        assertEquals(day + 25 * HOUR, Timeline.day(noon, 1, BERLIN));
        assertEquals(day - 24 * HOUR, Timeline.day(noon, -1, BERLIN));
        assertEquals(
                Instant.parse("2026-10-25T19:15:00Z").toEpochMilli(),
                Timeline.clock(noon, 20, 15, BERLIN));
        long spring = Instant.parse("2026-03-29T10:00:00Z").toEpochMilli();
        assertEquals(
                Instant.parse("2026-03-29T18:15:00Z").toEpochMilli(),
                Timeline.clock(spring, 20, 15, BERLIN));
    }

    @Test
    public void scaleTurnsTimeIntoPlacesAndBack() {
        TimeScale scale = new TimeScale(10 * HOUR, 200, 60);
        assertEquals(100, scale.x((long) (10.5 * HOUR)), 0);
        assertEquals(-200, scale.x(9 * HOUR), 0);
        assertEquals((long) (10.5 * HOUR), scale.time(100));
        assertEquals(3, scale.row(200));
        assertEquals(0, scale.row(-1));
        assertEquals(180, scale.y(3));
    }
}
