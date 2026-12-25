package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.*;
import java.util.*;

public class ControlsTest {
    @Test
    public void subtitleCopyRetainsUtf8AndKnownExtension() throws Exception {
        byte[] text = "1\n00:00:01,000 --> 00:00:02,000\nПривет!".getBytes("UTF-8");
        var output = new ByteArrayOutputStream();
        Controls.copySubtitle(new ByteArrayInputStream(text), output);
        assertArrayEquals(text, output.toByteArray());
        assertEquals(".ass", Controls.suffix("../../Clip.ASS"));
        assertEquals(".srt", Controls.suffix("something.mp4"));
    }

    @Test
    public void refusesOversizeSubtitle() {
        assertThrows(
                IOException.class,
                () ->
                        Controls.copySubtitle(
                                new ByteArrayInputStream(new byte[8 * 1024 * 1024 + 1]),
                                new ByteArrayOutputStream()));
    }

    @Test
    public void horizontalDragMovesOneMinutePerHalfScreen() {
        assertEquals(90000, Controls.scrub(30000, .5f, 180000));
        assertEquals(0, Controls.scrub(30000, -.5f, 180000));
        assertEquals(60000, Controls.scrub(30000, .5f, 60000));
    }

    @Test
    public void verticalGesturesCannotExceedSystemBounds() {
        assertEquals(1, Controls.level(.9f, .4f), .001);
        assertEquals(0, Controls.level(.5f, -.7f), .001);
        assertEquals(.6, Controls.level(.4f, .2f), .001);
    }

    @Test
    public void swipesFromTheEdgesBelongToTheSystem() {
        assertTrue(Controls.inside(100, 100, 1000, 500, 24, 24, 24, 24));
        assertTrue(Controls.inside(24, 24, 1000, 500, 24, 24, 24, 24));
        assertFalse(Controls.inside(23, 100, 1000, 500, 24, 24, 24, 24));
        assertFalse(Controls.inside(977, 100, 1000, 500, 24, 24, 24, 24));
        assertFalse(Controls.inside(500, 10, 1000, 500, 24, 24, 24, 24));
        assertFalse(Controls.inside(500, 477, 1000, 500, 24, 24, 24, 24));
    }

    @Test
    public void sidesOfTheScreen() {
        assertEquals(-1, Controls.side(340, 1000));
        assertEquals(0, Controls.side(500, 1000));
        assertEquals(1, Controls.side(660, 1000));
    }
}
