package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class MediaFormatsTest {
    @Test
    public void containersAreNamed() {
        assertEquals("MP4", MediaFormats.container("video/mp4", "x.mkv"));
        assertEquals("Matroska", MediaFormats.container("video/x-matroska", ""));
        assertEquals("MPEG-TS", MediaFormats.container("video/mp2ts", ""));
        assertEquals("AVI", MediaFormats.container("", "Film.avi"));
        assertEquals("Matroska", MediaFormats.container(null, "Film.mkv"));
        assertEquals("", MediaFormats.container(null, "Film"));
        assertEquals("", MediaFormats.container(null, "Dr. Who and the rest"));
    }

    @Test
    public void colourSpacesAreNamed() {
        assertEquals("BT.709 · SDR", MediaFormats.colour(1, 3, 0));
        assertEquals("BT.2020 · HDR10 (PQ) · limited", MediaFormats.colour(6, 6, 2));
        assertEquals("BT.2020 · HLG · full", MediaFormats.colour(6, 7, 1));
        assertEquals("", MediaFormats.colour(0, 0, 0));
    }

    @Test
    public void clipsUseTheContainerThatFits() {
        var mp4 = ClipFormat.of(List.of("video/avc", "audio/mp4a-latm", "text/x-ssa"));
        assertEquals(ClipFormat.Container.MP4, mp4.container());
        assertEquals(List.of(0, 1), mp4.tracks());
        assertFalse(mp4.silent());
        var webm = ClipFormat.of(List.of("audio/opus", "video/x-vnd.on2.vp9"));
        assertEquals(ClipFormat.Container.WEBM, webm.container());
        assertEquals(List.of(0, 1), webm.tracks());
        var silent = ClipFormat.of(List.of("video/hevc", "audio/ac3", "audio/vnd.dts"));
        assertEquals(List.of(0), silent.tracks());
        assertTrue(silent.silent());
        assertFalse("there was no sound", ClipFormat.of(List.of("video/avc")).silent());
        assertNull(ClipFormat.of(List.of("video/mpeg2", "audio/mp4a-latm")));
        assertNull(ClipFormat.of(List.of()));
    }

    @Test
    public void fileNamesAreSafe() {
        assertEquals("Show S01E01 01.02.03.png", MediaFormats.file("Show S01E01.mkv", 3_723_000, "png"));
        assertEquals("a b c 00.05.mp4", MediaFormats.file("a/b:c", 5000, "mp4"));
        assertEquals("Kadr 00.05.mp4", MediaFormats.file("///", 5000, "mp4"));
        assertTrue(MediaFormats.file("x".repeat(500), 5000, "mp4").length() < 120);
    }
}
