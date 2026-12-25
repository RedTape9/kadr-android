package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class MultiTest {
    private static final long GIGABYTE = 1L << 30;

    private static void fits(List<MultiLayout.Area> areas, int count, int width, int height) {
        assertEquals(count, areas.size());
        for (int i = 0; i < count; i++) {
            MultiLayout.Area a = areas.get(i);
            assertTrue(
                    a.toString(),
                    a.left() >= 0
                            && a.top() >= 0
                            && a.width() > 0
                            && a.height() > 0
                            && a.left() + a.width() <= width
                            && a.top() + a.height() <= height);
            for (MultiLayout.Area b : areas.subList(i + 1, count))
                assertTrue(
                        a + " covers " + b,
                        a.left() + a.width() <= b.left()
                                || b.left() + b.width() <= a.left()
                                || a.top() + a.height() <= b.top()
                                || b.top() + b.height() <= a.top());
        }
    }

    @Test
    public void picturesNeverOverlap() {
        for (int count = 1; count <= MultiLimit.MOST; count++)
            for (int[] size : new int[][] {{1920, 1080}, {360, 720}, {720, 360}, {601, 607}}) {
                fits(MultiLayout.grid(count, size[0], size[1]), count, size[0], size[1]);
                fits(MultiLayout.focus(count, size[0], size[1]), count, size[0], size[1]);
            }
    }

    @Test
    public void gridFollowsTheShapeOfTheScreen() {
        List<MultiLayout.Area> wide = MultiLayout.grid(4, 1920, 1080);
        assertEquals(new MultiLayout.Area(960, 540, 960, 540), wide.get(3));
        List<MultiLayout.Area> upright = MultiLayout.grid(2, 360, 720);
        assertEquals("One above the other", 360, upright.get(1).top());
        assertEquals("Centred", 480, MultiLayout.grid(3, 1920, 1080).get(2).left());
    }

    @Test
    public void firstPictureIsTheLargest() {
        for (int count = 2; count <= MultiLimit.MOST; count++)
            for (int[] size : new int[][] {{1920, 1080}, {360, 720}}) {
                var areas = MultiLayout.focus(count, size[0], size[1]);
                for (var each : areas.subList(1, count))
                    assertTrue(each.width() * each.height() < areas.get(0).width() * areas.get(0).height());
            }
    }

    @Test
    public void weakDevicesGetFewerPictures() {
        assertEquals(9, MultiLimit.of(32, 8, 8 * GIGABYTE - 400_000_000L, false));
        assertEquals(6, MultiLimit.of(32, 8, 6 * GIGABYTE - 400_000_000L, false));
        assertEquals(4, MultiLimit.of(16, 8, 4 * GIGABYTE - 400_000_000L, false));
        assertEquals(2, MultiLimit.of(16, 4, 2 * GIGABYTE, false));
        assertEquals(2, MultiLimit.of(16, 8, 8 * GIGABYTE, true));
        assertEquals("Its decoders decide", 3, MultiLimit.of(3, 8, 12 * GIGABYTE, false));
        assertEquals("Nothing known", 4, MultiLimit.of(0, 8, 12 * GIGABYTE, false));
        assertEquals(1, MultiLimit.of(1, 8, 12 * GIGABYTE, false));
    }

    @Test
    public void lostPicturesAreNoticed() {
        assertTrue(MultiLimit.overloaded(100, 50));
        assertFalse(MultiLimit.overloaded(100, 5));
        assertFalse("Just started", MultiLimit.overloaded(5, 20));
    }
}
