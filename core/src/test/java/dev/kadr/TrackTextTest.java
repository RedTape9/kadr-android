package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class TrackTextTest {
    @Test
    public void languageCodesBecomeTags() {
        assertEquals("de", Languages.tag("ger"));
        assertEquals("de", Languages.tag("deu"));
        assertEquals("de", Languages.tag("DE"));
        assertEquals("en", Languages.tag("eng"));
        assertEquals("fr", Languages.tag("fre"));
        assertEquals("pt-BR", Languages.tag("pt-BR"));
        assertEquals("", Languages.tag("und"));
        assertEquals("", Languages.tag(""));
        assertEquals("qqq", Languages.tag("qqq"));
    }

    @Test
    public void codecsHaveShortNames() {
        assertEquals("AC-3", Codecs.name("A52 Audio (aka AC3)"));
        assertEquals("E-AC-3", Codecs.name("A/52 B Audio (aka E-AC3)"));
        assertEquals("DTS", Codecs.name("DTS Audio"));
        assertEquals("AAC", Codecs.name("MPEG AAC Audio"));
        assertEquals("MP3", Codecs.name("MPEG Audio layer 3"));
        assertEquals("H.264", Codecs.name("H264 - MPEG-4 AVC (part 10)"));
        assertEquals("HEVC", Codecs.name("MPEG-H Part2/HEVC (H.265)"));
        assertEquals("Something new", Codecs.name("Something new"));
        assertEquals("", Codecs.name(""));
    }

    @Test
    public void channelsAreCountedTheUsualWay() {
        assertEquals("", Codecs.channels(0));
        assertEquals("1.0", Codecs.channels(1));
        assertEquals("2.0", Codecs.channels(2));
        assertEquals("5.1", Codecs.channels(6));
        assertEquals("7.1", Codecs.channels(8));
        assertEquals("4.0", Codecs.channels(4));
    }

    @Test
    public void inventedNamesAreRecognised() {
        assertEquals("", Languages.title("Track 2 - [German]"));
        assertEquals("", Languages.title("Spur 1"));
        assertEquals("Commentary", Languages.title("Commentary - [English]"));
        assertEquals("Director’s cut", Languages.title("Director’s cut"));
        assertEquals("", Languages.title(""));
    }
}
