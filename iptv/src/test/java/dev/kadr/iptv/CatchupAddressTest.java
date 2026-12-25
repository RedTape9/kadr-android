package dev.kadr.iptv;

import static org.junit.Assert.*;

import org.junit.Test;

import java.time.*;

public class CatchupAddressTest {
    /** Half past eight in the evening in Berlin; an hour and a half long. */
    private static final long START = Instant.parse("2026-07-01T18:30:05Z").toEpochMilli();

    private static final long STOP = START + 90 * 60_000;
    private static final long NOW = Instant.parse("2026-07-02T10:00:00Z").toEpochMilli();
    private static final String S = "" + START / 1000, E = "" + STOP / 1000, N = "" + NOW / 1000;
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final ZoneId LONDON = ZoneId.of("Europe/London");

    private static String of(String mode, String source, String live, ZoneId zone) {
        return CatchupAddress.of(new Catchup(mode, source, 7), live, START, STOP, NOW, zone);
    }

    private static void check(String expected, String mode, String source, String live) {
        assertEquals(mode + " " + live, expected, of(mode, source, live, BERLIN));
    }

    @Test
    public void defaultReplacesTheAddress() {
        String[][] table = {
            {"http://a/${start}/${end}", "http://a/" + S + "/" + E},
            {"http://a/{utc}-{duration}.m3u8", "http://a/" + S + "-5400.m3u8"},
            {"http://a/{utc}/{utcend}/{lutc}", "http://a/" + S + "/" + E + "/" + N},
            {"http://a/${timestamp}/${now}", "http://a/" + N + "/" + N},
            {"http://a/{duration:60}/{offset:1}", "http://a/90/" + (NOW - START) / 1000},
            {"http://a/{Y}-{m}-{d}:{H}-{M}-{S}", "http://a/2026-07-01:20-30-05"},
            {"http://a/{start:Y-m-d_H-M}/{end:H}", "http://a/2026-07-01_20-30/22"},
            {"http://a/{utc:YmdHMS}", "http://a/20260701203005"},
            {"http://a/${(b)yyyyMMddHHmmss}", "http://a/20260701203005"},
            {"http://a/${(b)yyyy-MM-dd'T'HH:mm|UTC}", "http://a/2026-07-01T18:30"},
            {"http://a/${(e)HHmm}", "http://a/2200"},
            {"http://a/{unknown}/x", "http://a/{unknown}/x"},
        };
        for (String[] row : table) check(row[1], "default", row[0], "http://live/1");
    }

    @Test
    public void appendContinuesTheAddress() {
        check("http://h/1.m3u8?utc=" + S, "append", "?utc={utc}", "http://h/1.m3u8");
        check("http://h/1?t=x&utc=" + S, "append", "&utc={utc}", "http://h/1?t=x");
        check("http://h/1?t=x&utc=" + S, "append", "?utc={utc}", "http://h/1?t=x");
    }

    @Test
    public void shiftAddsTheUsualParameters() {
        String times = "utc=" + S + "&lutc=" + N;
        for (String mode : new String[] {"shift", "timeshift", "default", "append"}) {
            check("http://h/1?" + times, mode, "", "http://h/1");
            check("http://h/1?t=x&" + times, mode, "", "http://h/1?t=x");
        }
    }

    @Test
    public void flussonicRewritesTheFile() {
        String[][] table = {
            {"http://h/c/index.m3u8", "http://h/c/index-" + S + "-5400.m3u8"},
            {"http://h/c/video.m3u8?token=x", "http://h/c/video-" + S + "-5400.m3u8?token=x"},
            {"http://h/a/c/mono.m3u8", "http://h/a/c/mono-" + S + "-5400.m3u8"},
            {"http://h/c/mpegts?token=x", "http://h/c/timeshift_abs-" + S + ".ts?token=x"},
            {"http://h/c/stream.ts", "http://h/c/timeshift_abs-" + S + ".ts"},
            {"http://h/c", null},
        };
        for (String[] row : table) check(row[1], "flussonic", "", row[0]);
        for (String mode : new String[] {"fs", "flussonic-hls"})
            check("http://h/c/index-" + S + "-5400.m3u8", mode, "", "http://h/c/index.m3u8");
        check(
                "http://h/c/timeshift_abs-" + S + ".ts",
                "flussonic-ts",
                "",
                "http://h/c/index.m3u8");
    }

    @Test
    public void runningProgrammesHaveNoEndYet() {
        long now = START + 30 * 60_000;
        assertEquals(
                "http://h/c/index-timeshift_abs-" + S + ".m3u8",
                CatchupAddress.of(
                        new Catchup("flussonic", "", 1),
                        "http://h/c/index.m3u8",
                        START,
                        STOP,
                        now,
                        BERLIN));
    }

    @Test
    public void xtreamUsesTheClockOfTheServer() {
        String[][] table = {
            {"http://h:80/live/u/p/5.ts", "http://h:80/timeshift/u/p/90/%s/5.ts"},
            {"http://h/u/p/5", "http://h/timeshift/u/p/90/%s/5.ts"},
            {"http://h/x/live/u/p/5.m3u8", "http://h/x/timeshift/u/p/90/%s/5.m3u8"},
            {"http://h/5.ts", null},
        };
        for (String[] row : table) {
            String berlin = row[1] == null ? null : String.format(row[1], "2026-07-01:20-30");
            String london = row[1] == null ? null : String.format(row[1], "2026-07-01:19-30");
            assertEquals(berlin, of("xc", "", row[0], BERLIN));
            assertEquals(london, of("xc", "", row[0], LONDON));
        }
    }

    @Test
    public void unknownWaysAreRefused() {
        assertNull(of("vod", "", "http://h/1", BERLIN));
        assertNull(of("something", "", "http://h/1", BERLIN));
        assertEquals(
                "A source of its own always works",
                "http://a/" + S,
                of("vod", "http://a/{utc}", "http://h/1", BERLIN));
        assertNull("No other files", of("default", "file:///sdcard/{utc}", "http://h/1", BERLIN));
    }

    @Test
    public void xtreamOnlyKnowsMinutes() {
        assertEquals(60_000, CatchupAddress.precision(new Catchup("xc", "", 1)));
        assertEquals(1000, CatchupAddress.precision(new Catchup("shift", "", 1)));
    }
}
