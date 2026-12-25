package dev.kadr.iptv;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class InfoTest {
    private static Episode episode(int season, int number) {
        return new Episode(
                season + "x" + number, season, number, "", "", "", 0, new Stream("http://h/1"));
    }

    @Test
    public void episodesFollowEachOtherAcrossSeasons() {
        List<Season> seasons =
                Season.of(List.of(episode(0, 1), episode(1, 1), episode(1, 2), episode(2, 1)));
        assertEquals("1x2", Season.step(seasons, "1x1", 1).key());
        assertEquals("2x1", Season.step(seasons, "1x2", 1).key());
        assertEquals("1x2", Season.step(seasons, "2x1", -1).key());
        assertNull(Season.step(seasons, "2x1", 1));
        assertNull("Specials stay among themselves", Season.step(seasons, "0x1", 1));
        assertNull(Season.step(seasons, "1x1", -1));
        assertNull(Season.step(seasons, "gone", 1));
    }

    @Test
    public void trailersOnlyLeadToYouTube() {
        String video = "https://www.youtube.com/watch?v=abc-_123XYZ";
        for (String text :
                List.of(
                        "abc-_123XYZ",
                        "https://youtu.be/abc-_123XYZ?t=5",
                        "http://www.youtube.com/watch?a=b&v=abc-_123XYZ&c=d",
                        "https://www.youtube.com/embed/abc-_123XYZ"))
            assertEquals(text, video, Details.trailer(text));
        for (String text :
                List.of("", "x", "http://evil/abc-_123XYZ", "intent://abc-_123XYZ", "javascript:1"))
            assertEquals(text, "", Details.trailer(text));
    }
}
