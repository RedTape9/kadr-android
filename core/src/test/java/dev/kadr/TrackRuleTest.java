package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.TrackRule.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.Collectors;

public class TrackRuleTest {
    /** Such as "de", "en:Commentary" or "+de:Film.de.srt" for a file beside the video. */
    private static List<Option> options(String text) {
        return Arrays.stream(text.split(","))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .map(
                        part -> {
                            boolean own = part.startsWith("+");
                            String[] parts = (own ? part.substring(1) : part).split(":", 2);
                            return new Option(
                                    part, parts[0].equals("?") ? "" : parts[0], parts.length > 1 ? parts[1] : "", own);
                        })
                .collect(Collectors.toList());
    }

    private static void check(
            String audio, String subtitles, String heard, String read, Mode mode, String expected) {
        List<Option> sounds = options(audio);
        Choice found =
                TrackRule.choose(
                        sounds,
                        sounds.isEmpty() ? null : sounds.get(0),
                        options(subtitles),
                        TrackRule.languages(heard),
                        TrackRule.languages(read),
                        mode);
        String actual =
                (found.audio() == null ? "-" : found.audio().id())
                        + " | "
                        + (found.subtitle() == null ? "-" : found.subtitle().id());
        assertEquals(audio + " / " + subtitles + " / " + mode, expected, actual);
    }

    @Test
    public void followsTheTable() {
        Mode foreign = Mode.FOREIGN, always = Mode.ALWAYS, forced = Mode.FORCED;
        // sound | subtitles | wanted sound | understood | mode | result
        check("en,de", "en,de", "de,en", "de", foreign, "de | -");
        check("en,fr", "en,de", "de,en", "de", foreign, "en | de");
        check("fr,en", "en,de", "", "de", foreign, "- | de");
        check("de,en", "en,de", "", "de", foreign, "- | -");
        check("ja,en", "en,fr", "ja", "de,en", foreign, "ja | en");
        check("ja", "fr", "", "de,en", foreign, "- | -");
        check("de", "en,de", "", "de", always, "- | de");
        check("en", "de", "", "de", Mode.NEVER, "- | -");
        check("de-AT", "de", "", "de", foreign, "- | -");
        check("en", "pt-BR", "", "pt", foreign, "- | pt-BR");
        // Forced ones
        check("de", "de:Forced,de", "", "de", foreign, "- | de:Forced");
        check("en", "de:Forced,de", "", "de", foreign, "- | de");
        check("en", "de:Forced", "", "de", foreign, "- | de:Forced");
        check("en", "de:Forced,de", "", "de", forced, "- | de:Forced");
        check("de", "de:Forced,de", "", "de", Mode.NEVER, "- | -");
        // Commentaries and subtitles for the hard of hearing come second
        check("de:Kommentar,de", "", "de", "de", foreign, "de | -");
        check("en", "de:SDH,de", "", "de", foreign, "- | de");
        check("en", "de:SDH", "", "de", foreign, "- | de:SDH");
        // Files beside the video
        check("en", "de,+de:Film.de.srt", "", "de", foreign, "- | +de:Film.de.srt");
        check("en", "+?:Film.srt", "", "de", foreign, "- | +?:Film.srt");
        check("en", "+?:Film.srt,de", "", "de", foreign, "- | de");
        check("de", "+?:Film.srt", "", "de", foreign, "- | -");
        check("?", "+?:Film.srt", "", "de", foreign, "- | +?:Film.srt");
        check("?", "de", "", "de", foreign, "- | -");
        check("", "de", "", "de", always, "- | de");
        check("", "", "de", "de", always, "- | -");
    }

    @Test
    public void readsLanguagesFromTypedTextAndFileNames() {
        assertEquals(List.of("de", "en"), TrackRule.languages(" DE, eng;de und"));
        assertEquals("de", TrackRule.languageOf("Film.de.srt", "Film.mkv"));
        assertEquals("de", TrackRule.languageOf("film.GER.forced.srt", "Film.mkv"));
        assertEquals("de", TrackRule.languageOf("Film.Deutsch.srt", "Film.mkv"));
        assertEquals("ru", TrackRule.languageOf("Film.русский.srt", "Film.mkv"));
        assertEquals("en", TrackRule.languageOf("Film_English.srt", "Film.mkv"));
        assertEquals("", TrackRule.languageOf("Film.srt", "Film.mkv"));
        assertEquals("", TrackRule.languageOf("Das.Ist.Es.srt", "Das.Ist.Es.mkv"));
        assertTrue(new Option("1", "de", "Film.forced.srt", true).forced());
        assertFalse(new Option("1", "de", "Enforced.srt", true).forced());
    }
}
