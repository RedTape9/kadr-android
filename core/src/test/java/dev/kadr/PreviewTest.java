package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class PreviewTest {
    @Test
    public void nearbyTimesShareOnePicture() {
        long film = 7_200_000;
        assertEquals(Preview.slot(1_000_000, film), Preview.slot(1_005_000, film));
        Set<Long> slots = new HashSet<>();
        for (long time = 0; time <= film; time += 500) slots.add(Preview.slot(time, film));
        assertTrue(slots.size() + " pictures", slots.size() <= Preview.MOST + 1);
        for (long slot : slots) assertTrue(slot >= 0 && slot <= film);
        assertEquals("short clips are finer", 3000, Preview.slot(3100, 20_000));
        assertEquals(0, Preview.slot(-5, 0));
    }

    @Test
    public void onlyFilesAndSeekableDownloadsHavePictures() {
        assertTrue(Preview.possible("content://a/1", 60_000, true));
        assertTrue(Preview.possible("https://a.example/film.mp4", 60_000, true));
        assertFalse(Preview.possible("https://a.example/live.m3u8", 60_000, true));
        assertFalse(Preview.possible("https://a.example/film.mp4?x=.m3u8", 0, true));
        assertFalse(Preview.possible("rtsp://a.example/film", 60_000, true));
        assertFalse(Preview.possible("content://a/1", 60_000, false));
        assertFalse(Preview.possible("content://a/1", 0, true));
    }

    @Test
    public void followsTheFingerButStaysOnTheScreen() {
        assertEquals(300, Preview.left(400, 200, 1000));
        assertEquals(0, Preview.left(20, 200, 1000));
        assertEquals(800, Preview.left(990, 200, 1000));
        assertEquals("wider than the screen", 0, Preview.left(50, 200, 100));
    }

    @Test
    public void chaptersAreFoundByTime() {
        List<Chapter> chapters =
                List.of(new Chapter("A", 0, 5000), new Chapter("B", 5000, 5000));
        assertEquals(0, Chapter.at(chapters, 4999));
        assertEquals(1, Chapter.at(chapters, 5000));
        assertEquals(1, Chapter.at(chapters, 99_000));
        assertEquals(-1, Chapter.at(List.of(), 0));
        assertEquals(-1, Chapter.at(List.of(new Chapter("late", 100, 5)), 50));
    }
}
