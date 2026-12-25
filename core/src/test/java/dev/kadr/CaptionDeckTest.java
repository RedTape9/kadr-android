package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.CaptionDeck.*;

import org.junit.Test;

import java.util.*;

public class CaptionDeckTest {
    private static final Source DE = new Source("de", "Film.de.srt", "de", false);
    private static final Source EN = new Source("en", "Film.en.srt", "en", false);
    private final Map<String, Choice> saved = new HashMap<>();
    private final Map<String, List<Source>> files = new HashMap<>();
    private final Store store =
            new Store() {
                public void saveChoice(String video, Choice choice) {
                    saved.put(video, choice);
                }

                public void saveSource(String video, Source source) {
                    files.computeIfAbsent(video, unused -> new ArrayList<>()).add(source);
                }

                public void forgetCaptions(String video) {
                    saved.remove(video);
                    files.remove(video);
                }
            };
    private CaptionDeck deck = new CaptionDeck(store);

    private static Captions captions(String text) {
        return Captions.parse("1\n00:00:10,000 --> 00:00:11,000\n" + text);
    }

    private String text(int slot, long time) {
        List<Cue> cues = deck.at(slot, time);
        return cues.isEmpty() ? "" : cues.get(0).text();
    }

    @Test
    public void twoFilesRunAtOnceWithTheirOwnTiming() {
        deck.open("v", List.of(DE, EN), true);
        deck.choose(CaptionDeck.FIRST, DE);
        deck.choose(CaptionDeck.SECOND, EN);
        assertEquals(List.of(DE, EN), deck.missing());
        deck.loaded(DE, captions("Hallo"));
        deck.loaded(EN, captions("Hello"));
        assertEquals("Hallo", text(CaptionDeck.FIRST, 10_000));
        assertEquals("Hello", text(CaptionDeck.SECOND, 10_000));
        deck.timing(CaptionDeck.SECOND, Timing.NONE.withDelay(-10));
        assertEquals("Hello", text(CaptionDeck.SECOND, 9_990));
        assertEquals("", text(CaptionDeck.SECOND, 9_989));
        assertEquals("", text(CaptionDeck.FIRST, 9_999));
    }

    @Test
    public void choicesSurviveARestartAndAnotherVideo() {
        deck.open("v", List.of(DE), true);
        deck.choose(CaptionDeck.FIRST, DE);
        deck.timing(CaptionDeck.FIRST, new Timing(250, Timing.Rate.FILM_TO_PAL));
        deck.open("w", List.of(EN), true);
        assertNull(deck.source(CaptionDeck.FIRST));
        assertEquals(Timing.NONE, deck.timing(CaptionDeck.FIRST));
        deck = new CaptionDeck(store);
        deck.load(files, saved);
        deck.open("v", List.of(DE), true);
        assertEquals(DE, deck.source(CaptionDeck.FIRST));
        assertEquals(250, deck.timing(CaptionDeck.FIRST).delay());
    }

    @Test
    public void suggestionsAreNotRememberedButDecisionsAre() {
        deck.open("v", List.of(DE), true);
        deck.suggest(DE);
        assertEquals(DE, deck.source(CaptionDeck.FIRST));
        assertFalse(deck.decided());
        assertTrue(saved.isEmpty());
        deck.choose(CaptionDeck.FIRST, null);
        assertTrue(deck.decided());
        assertNull(deck.source(CaptionDeck.FIRST));
        deck.open("v", List.of(DE), false);
        deck.open("x", List.of(DE), false);
        deck.choose(CaptionDeck.FIRST, DE);
        assertEquals(Set.of("v"), saved.keySet());
    }

    @Test
    public void movingSuggestedSubtitlesKeepsThem() {
        deck.open("v", List.of(DE), true);
        deck.suggest(DE);
        deck.timing(CaptionDeck.FIRST, Timing.NONE.withDelay(50));
        assertEquals(DE, deck.source(CaptionDeck.FIRST));
        assertEquals("de", saved.get("v").first());
    }

    @Test
    public void addedFilesStayWithTheirVideoUntilItIsForgotten() {
        Source own = new Source("own", "x.srt", "", true);
        deck.open("v", List.of(), true);
        deck.add("v", own, true);
        deck.add("other", EN, true);
        assertEquals(List.of(own), deck.sources());
        deck.open("w", List.of(), true);
        deck.open("v", List.of(DE), true);
        assertEquals(List.of(own, DE), deck.sources());
        deck.forget("v");
        assertEquals(Set.of("other"), files.keySet());
        assertEquals(List.of(), deck.kept("v"));
    }

    @Test
    public void frameRatesStretchTime() {
        Timing pal = Timing.NONE.withRate(Timing.Rate.FILM_TO_PAL);
        // One hour of film runs 57:32 on television.
        assertEquals(3_600_000, pal.inside(3_452_548), 1);
        assertEquals(1000, new Timing(500, Timing.Rate.SAME).inside(1500));
        assertEquals(Timing.LONGEST, new Timing(Long.MAX_VALUE, Timing.Rate.SAME).delay());
    }

    @Test
    public void theClockRunsBetweenReportsWithoutGoingBack() {
        CaptionClock clock = new CaptionClock();
        assertEquals(1000, clock.time(1000, true, 1, 0));
        assertEquals(1100, clock.time(1000, true, 1, 100));
        assertEquals("The report comes late", 1100, clock.time(1050, true, 1, 110));
        assertEquals(1250, clock.time(1050, true, 2, 210));
        assertEquals("A jump back is a jump", 200, clock.time(200, true, 1, 300));
        assertEquals("Paused", 200, clock.time(200, false, 1, 900));
        assertEquals("Stalled", 1700, clock.time(200, true, 1, 90_000));
    }
}
