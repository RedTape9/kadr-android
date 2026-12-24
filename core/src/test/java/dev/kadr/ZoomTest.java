package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class ZoomTest {
    @Test
    public void pinchKeepsThePointBetweenTheFingers() {
        // A point a quarter to the right of the centre stays there.
        Zoom zoom = Zoom.NONE.pinch(2, .25f, 0);
        assertEquals(2, zoom.factor(), 0);
        assertEquals(-.25f, zoom.x(), .001);
        assertEquals(0, zoom.y(), .001);
        assertEquals(Zoom.NONE, zoom.pinch(.5f, .25f, 0));
    }

    @Test
    public void picturesCannotBePushedAway() {
        Zoom zoom = Zoom.NONE.pinch(3, 0, 0).move(9, -9);
        assertEquals(1, zoom.x(), .001);
        assertEquals(-1, zoom.y(), .001);
        assertEquals(Zoom.NONE, Zoom.NONE.move(.5f, .5f));
        Zoom smaller = zoom.pinch(.5f, 0, 0);
        assertEquals(.25f, smaller.x(), .001);
    }

    @Test
    public void factorStaysInRange() {
        assertEquals(MediaEngine.MAX_ZOOM, Zoom.NONE.pinch(50, 0, 0).factor(), 0);
        assertEquals(Zoom.NONE, Zoom.NONE.pinch(.1f, .5f, .5f));
        assertEquals("almost nothing is nothing", Zoom.NONE, Zoom.NONE.pinch(1.02f, 0, 0));
        assertEquals(Zoom.NONE, new Zoom(Float.NaN, 0, 0));
        assertEquals(Zoom.NONE, new Zoom(1, Float.NaN, 3));
    }

    @Test
    public void smallPinchesStillAddUp() {
        Zoom.Pinch pinch = new Zoom.Pinch(Zoom.NONE);
        Zoom zoom = Zoom.NONE;
        for (int i = 0; i < 100; i++) zoom = pinch.pinch(1.01f, 0, 0);
        assertEquals(Math.pow(1.01, 100), zoom.factor(), .01);
    }
}
