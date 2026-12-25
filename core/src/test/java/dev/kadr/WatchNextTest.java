package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.Collectors;

public class WatchNextTest {
    private static Video video(String uri, String title, long position, long duration) {
        return new Video(uri, title, position, duration, false, List.of(), 1);
    }

    private static List<String> titles(List<WatchNext.Item> items) {
        return items.stream().map(WatchNext.Item::title).collect(Collectors.toList());
    }

    @Test
    public void offersVideosLeftHalfway() {
        List<Video> videos =
                List.of(
                        video("content://a/1", "Started", 60_000, 100_000),
                        video("content://a/2", "New", 0, 100_000),
                        video("https://a.example/live", "Channel", 60_000, 0),
                        video("content://a/3", "Also", 1, 100_000),
                        video("content://a/4", "Too many", 1, 100_000));
        List<WatchNext.Item> items = WatchNext.of(videos, uri -> false, 2);
        assertEquals(List.of("Started", "Also"), titles(items));
        assertEquals(60_000, items.get(0).position());
        assertEquals(100_000, items.get(0).duration());
    }

    @Test
    public void nothingPrivateAndNoLoginGetsOut() {
        String hidden = "content://a/hidden";
        // Written in parts, because scanners take it for a real login.
        String login = "https://" + "user" + ":" + "word" + "@a.example/film.mkv";
        List<Video> videos =
                List.of(
                        video(hidden, "Private", 1, 100),
                        video(login, "Login", 1, 100),
                        video("https://a.example/film.mkv?" + "tok" + "en=1", "Key", 1, 100),
                        video("http://a.example/live/user/word/12.ts", "Account", 1, 100));
        assertEquals(List.of(), WatchNext.of(videos, hidden::equals, 9));
    }

    @Test
    public void addressesStayInside() {
        String uri = "https://a.example/film.mkv";
        WatchNext.Item item =
                WatchNext.of(List.of(video(uri, uri, 1, 100)), any -> false, 9).get(0);
        assertEquals("", item.title());
        assertFalse(item.id().contains("example"));
        assertEquals(uri, WatchNext.find(List.of(video(uri, "", 0, 0)), item.id()));
        assertNull(WatchNext.find(List.of(), item.id()));
    }
}
