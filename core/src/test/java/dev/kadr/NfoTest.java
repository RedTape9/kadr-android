package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class NfoTest {
    @Test
    public void readsAFilm() {
        Nfo.Description found =
                Nfo.read(
                        "\ufeff<?xml version=\"1.0\"?>\n<!-- a > b -->\n<movie><title>Tom &amp; Jerry &#x1F3AC;</title>"
                                + "<originaltitle>T</originaltitle><ratings><rating name=\"x\"><value>7,5</value></rating></ratings>"
                                + "<plot><![CDATA[Eine <b>Maus</b>]]></plot><year>1992</year><genre>Komödie</genre><genre>Zeichentrick</genre>"
                                + "<uniqueid type=\"imdb\" default=\"true\">tt0105616</uniqueid><uniqueid type='tmdb'>22582</uniqueid>"
                                + "<actor><name>Richard Kind</name><role>Tom</role></actor><empty/></movie>");
        MediaWork work = found.work();
        assertEquals("Tom & Jerry 🎬", work.title());
        assertEquals("Eine <b>Maus</b>", work.plot());
        assertEquals(7.5, work.rating(), 0);
        assertEquals(1992, work.year());
        assertEquals(List.of("Komödie", "Zeichentrick"), work.genres());
        assertEquals(List.of("Richard Kind"), work.cast());
        assertEquals(22582, work.tmdb());
        assertEquals("tt0105616", work.imdb());
        assertNull(found.episode());
    }

    @Test
    public void readsSeriesAndEpisodes() {
        assertEquals(
                MediaWork.Kind.SERIES,
                Nfo.read("<tvshow><title>Dark</title></tvshow>").work().ref().kind());
        MediaWork.Episode episode =
                Nfo.read(
                                "<episodedetails><title>Lügen</title><season>1</season><episode>2</episode><plot>p</plot></episodedetails>")
                        .episode();
        assertEquals(new MediaWork.Episode(1, 2, "Lügen", "p", ""), episode);
    }

    @Test
    public void hostileAndDamagedFilesAreHarmless() {
        String bomb =
                "<!DOCTYPE movie [<!ENTITY a \"aaaa\"><!ENTITY f SYSTEM \"file:///etc/passwd\">]>"
                        + "<movie><title>&a;&f;</title></movie>";
        assertEquals("&a;&f;", Nfo.read(bomb).work().title());
        assertNull(Nfo.read(""));
        assertNull(Nfo.read("https://www.imdb.com/title/tt0133093/"));
        assertNull(Nfo.read("<html><title>x</title></html>"));
        assertNull(Nfo.read("<movie><title>"));
        assertNull(Nfo.read("<a>".repeat(100_000)));
        assertNull(Nfo.read("<!DOCTYPE movie ["));
        assertNotNull(Nfo.read("<movie><title>A</title><x>" + "&lt;".repeat(50_000)));
    }
}
