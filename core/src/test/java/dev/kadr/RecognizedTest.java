package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.MediaWork.*;
import dev.kadr.Recognized.*;

import org.junit.Test;

import java.util.*;
import java.util.stream.Collectors;

public class RecognizedTest {
    private final List<String> writes = new ArrayList<>();
    private final Recognized recognized =
            new Recognized(
                    new Recognized.Store() {
                        public void saveWork(MediaWork work, String language) {
                            writes.add("work " + work.title());
                        }

                        public void saveEpisodes(Ref series, int season, List<Episode> episodes) {
                            writes.add("season " + season + " " + episodes.size());
                        }

                        public void saveLink(String name, Link link) {
                            writes.add((link == null ? "unlink " : "link ") + name);
                        }

                        public void clearLinks(Trust trust) {
                            writes.add("clear " + trust);
                        }
                    });

    static MediaWork work(Kind kind, String id, String title) {
        return new MediaWork(
                new Ref(Origin.TMDB, kind, id), title, "", 2000, "", 0, List.of(), List.of(), "", "", 1, "");
    }

    private static Link link(MediaWork work, String key, int season, int episode, Trust trust) {
        return new Link(work == null ? null : work.ref(), key, season, episode, trust, 1);
    }

    @Test
    public void aChoiceIsNeverReplacedByAGuess() {
        MediaWork right = work(Kind.MOVIE, "1", "Right"), wrong = work(Kind.MOVIE, "2", "Wrong");
        recognized.save(right, "de");
        recognized.save(wrong, "de");
        assertTrue(recognized.link("a", link(wrong, "m a", 0, 0, Trust.FOUND)));
        assertTrue(recognized.link("a", link(right, "m a", 0, 0, Trust.CHOSEN)));
        assertFalse(recognized.link("a", link(wrong, "m a", 0, 0, Trust.FOUND)));
        assertFalse(recognized.link("a", link(wrong, "m a", 0, 0, Trust.FILE)));
        assertEquals("Right", recognized.work("a").title());
        assertEquals("New files follow the choice", right.ref(), recognized.like("m a").ref());
        recognized.forgetAll(Trust.FOUND);
        assertEquals("Right", recognized.work("a").title());
        recognized.forget("a");
        assertNull(recognized.work("a"));
        assertNull(recognized.like("m a"));
    }

    @Test
    public void unchangedDecisionsAreNotWrittenAgain() {
        MediaWork film = work(Kind.MOVIE, "1", "Film");
        recognized.link("a", link(film, "m a", 0, 0, Trust.FILE));
        int count = writes.size();
        recognized.link("a", link(film, "m a", 0, 0, Trust.FILE));
        assertEquals(count, writes.size());
        recognized.removed("a");
        assertEquals("unlink a", writes.get(count));
    }

    private static Video video(String title) {
        return new Video("u:" + title, title, 0, 0, false, List.of(), 1);
    }

    private static List<Video> videos(String... titles) {
        return Arrays.stream(titles).map(RecognizedTest::video).collect(Collectors.toList());
    }

    @Test
    public void episodesFormSeasonsWithoutAnyCatalogue() {
        Titles titles = new Titles(recognized, video -> MediaName.parse(video.title()));
        List<Titles.Title> found =
                titles.group(
                        videos(
                                "Film.mkv",
                                "Dark.S02E01.mkv",
                                "Dark.S01E02.Lügen.mkv",
                                "dark 1x01.mkv",
                                "Dark.mkv"));
        assertEquals(
                List.of("Film", "Dark", "Dark"),
                found.stream().map(Titles.Title::name).collect(Collectors.toList()));
        Titles.Title dark = found.get(1);
        assertTrue(dark.series());
        assertEquals(Set.of(1, 2), dark.seasons().keySet());
        assertEquals("dark 1x01.mkv", dark.parts().get(0).video().title());
        assertEquals("Lügen", dark.parts().get(1).episode().title());
        assertFalse(found.get(2).series());
        assertEquals(3, titles.find(dark.key(), videos("Dark.S02E01.mkv", "Dark 1x01.mkv", "Dark.1x03.mkv", "x.mkv")).parts().size());
        assertNull(titles.find("s nothing", videos("x.mkv")));
    }

    @Test
    public void linkedVideosTakeNamesFromTheirWork() {
        MediaWork dark = work(Kind.SERIES, "7", "Dark (Serie)");
        recognized.save(dark, "de");
        recognized.save(dark.ref(), 1, List.of(new Episode(1, 1, "Geheimnisse", "p", "")));
        recognized.link("u:Dark.S01E01.mkv", link(dark, "s dark", 1, 1, Trust.FOUND));
        recognized.link("u:dunkel.mkv", link(dark, "", 1, 2, Trust.CHOSEN));
        Titles titles = new Titles(recognized, video -> MediaName.parse(video.title()));
        List<Titles.Title> found = titles.group(videos("dunkel.mkv", "Dark.S01E01.mkv"));
        assertEquals(1, found.size());
        assertEquals("Dark (Serie)", found.get(0).name());
        assertEquals("Geheimnisse", found.get(0).parts().get(0).episode().title());
        assertEquals(2, found.get(0).parts().get(1).number());
        assertTrue(recognized.knowsSeason(dark.ref(), 1));
        assertFalse(recognized.knowsSeason(dark.ref(), 2));
    }
}
