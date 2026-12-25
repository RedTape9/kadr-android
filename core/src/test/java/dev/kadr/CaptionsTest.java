package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.nio.charset.*;
import java.util.*;
import java.util.stream.Collectors;

public class CaptionsTest {
    private static List<String> texts(Captions captions) {
        return captions.cues().stream()
                .map(cue -> cue.start() + "-" + cue.end() + " " + cue.text() + (cue.place() == 2 ? "" : " @" + cue.place()))
                .collect(Collectors.toList());
    }

    @Test
    public void readsSubRip() {
        Captions found =
                Captions.parse(
                        "1\r\n00:00:01,000 --> 00:00:02,500\r\nHallo <i>du</i>\r\nda\r\n\r\n"
                                + "2\n00:00:03.5 --> 00:00:04,000 X1:1\n{\\an8}Oben\n3\n00:00:05,000 --> 00:00:06,000\nohne Leerzeile\n\nweiter\n\n"
                                + "4\n00:00:07,000 --> 00:00:06,000\nverkehrt\n\n5\n00:01:00,000 --> 00:01:01,000\n\n6\n100:00:00,000 --> 100:00:01,000\n1 < 2 > 1");
        assertEquals(
                List.of(
                        "1000-2500 Hallo du\nda",
                        "3500-4000 Oben @8",
                        "5000-6000 ohne Leerzeile\n\nweiter",
                        "360000000-360001000 1 < 2 > 1"),
                texts(found));
        List<Cue.Run> runs = found.cues().get(0).runs();
        assertEquals("du", runs.get(1).text());
        assertTrue(runs.get(1).italic());
        assertFalse(runs.get(2).italic());
    }

    @Test
    public void readsColoursAndEntities() {
        Cue cue =
                Captions.parse("1\n00:00:01,000 --> 00:00:02,000\n<font color=\"#ff8000\">A &amp; B</font> <b>c</b>")
                        .cues()
                        .get(0);
        assertEquals(new Cue.Run("A & B", false, false, false, 0xff8000), cue.runs().get(0));
        assertTrue(cue.runs().get(2).bold());
    }

    @Test
    public void readsWebVtt() {
        Captions found =
                Captions.parse(
                        "WEBVTT Kind: captions\n\nSTYLE\n::cue { color: red }\n\nNOTE 1 --> 2\n\nid\n00:01.000 --> 00:02.000 line:10% align:start\n<v Anna>Hallo <c.x>Welt</c>\n\n01:00:00.000 --> 01:00:01.000\n&lt;3&nbsp;x\n\ntext ohne zeit");
        assertEquals(List.of("1000-2000 Hallo Welt @8", "3600000-3601000 <3\u00a0x"), texts(found));
    }

    @Test
    public void readsSubStationAlpha() {
        Captions found =
                Captions.parse(
                        "[Script Info]\nTitle: x\n[V4+ Styles]\nFormat: Name, Fontname, PrimaryColour, Bold, Italic, Alignment\n"
                                + "Style: Default,Arial,&H00FFFFFF,0,0,2\nStyle: Sign,Arial,&H000000FF,-1,-1,8\n[Events]\n"
                                + "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                                + "Dialogue: 0,0:00:01.00,0:00:02.50,Default,,0,0,0,,Ja, {\\i1}gut{\\i0}\\Nso\n"
                                + "Dialogue: 0,0:00:03.00,0:00:04.00,Sign,,0,0,0,,Schild{\\an5\\pos(1,2)}\n"
                                + "Dialogue: 0,0:00:05.00,0:00:06.00,Default,,0,0,0,,{\\p1}m 0 0 l 1 1{\\p0}\n"
                                + "Comment: 0,0:00:05.00,0:00:06.00,Default,,0,0,0,,nein\nDialogue: kaputt");
        assertEquals(List.of("1000-2500 Ja, gut\nso", "3000-4000 Schild @5"), texts(found));
        Cue.Run sign = found.cues().get(1).runs().get(0);
        assertEquals(0xff0000, sign.color());
        assertTrue(sign.bold() && sign.italic());
        Captions old =
                Captions.parse(
                        "[Script Info]\n[V4 Styles]\nFormat: Name, Alignment\nStyle: D,6\n[Events]\nFormat: Marked, Start, End, Style, Text\nDialogue: Marked=0,0:00:01.00,0:00:02.00,*D,oben");
        assertEquals(List.of("1000-2000 oben @8"), texts(old));
    }

    @Test
    public void findsOverlappingSubtitlesInOrder() {
        Captions found =
                Captions.parse(
                        "1\n00:00:01,000 --> 00:00:10,000\nlang\n\n2\n00:00:02,000 --> 00:00:03,000\nkurz\n\n3\n00:00:20,000 --> 00:00:21,000\nspät");
        assertEquals(List.of(), found.at(999));
        assertEquals(1, found.at(1000).size());
        assertEquals(List.of("lang", "kurz"), found.at(2500).stream().map(Cue::text).collect(Collectors.toList()));
        assertEquals(List.of("lang"), found.at(3000).stream().map(Cue::text).collect(Collectors.toList()));
        assertEquals(List.of(), found.at(10_000));
        assertEquals(1, found.at(20_999).size());
    }

    @Test
    public void damagedFilesAreHarmless() {
        for (String text : List.of("", "\n\n", "1\n00:00:01,000 --> ", "WEBVTT", "[Events]\nDialogue: ,,,", "{\\an", "<html>"))
            assertEquals(text, 0, Captions.parse(text).cues().size());
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 20_000; i++) huge.append("00:00:01,000 --> 09:00:02,000\n").append("<".repeat(50)).append("\n\n");
        long start = System.nanoTime();
        Captions.parse(huge.toString());
        assertTrue(System.nanoTime() - start < 5_000_000_000L);
    }

    @Test
    public void recognizesEncodings() {
        String german = "Größe überall, schöne Grüße für Käthe";
        String russian = "Привет, как дела? Всё хорошо, спасибо большое.";
        String polish = "Zażółć gęślą jaźń, proszę państwa";
        assertEquals(german, decode(german, "UTF-8", ""));
        assertEquals(german, decode("\ufeff" + german, "UTF-8", ""));
        assertEquals(german, decode(german, "UTF-16LE", ""));
        assertEquals(german, decode(german, "UTF-16BE", ""));
        assertEquals(german, decode(german, "windows-1252", ""));
        assertEquals(german, decode(german, "windows-1252", "ru"));
        for (String charset : List.of("windows-1251", "KOI8-R", "IBM866")) {
            assertEquals(charset, russian, decode(russian, charset, "ru"));
            assertEquals(charset, russian, decode(russian, charset, "de"));
        }
        assertEquals(polish, decode(polish, "windows-1250", "pl"));
        assertEquals("مرحبا بك في البيت", decode("مرحبا بك في البيت", "windows-1256", "ar"));
        assertEquals("Günaydın, nasılsın şimdi", decode("Günaydın, nasılsın şimdi", "windows-1254", "tr"));
        byte[] data = russian.getBytes(Charset.forName("KOI8-R"));
        assertEquals(russian, TextEncoding.decode(data, "KOI8-R", ""));
        for (String name : TextEncoding.NAMES) if (!name.isEmpty()) assertTrue(name, Charset.isSupported(name));
    }

    private static String decode(String text, String charset, String language) {
        return TextEncoding.decode(text.getBytes(Charset.forName(charset)), "", language);
    }
}
