package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class TitleShelvesTest {
    private static Titles.Part part(String uri, long position, long duration, long seen) {
        return new Titles.Part(
                new Video(uri, uri, position, duration, false, List.of(), seen), null, null);
    }

    private static Titles.Title title(String name, boolean series, int year, Titles.Part... parts) {
        return new Titles.Title(name, series, name, year, null, List.of(parts));
    }

    private static List<String> names(List<Titles.Title> titles) {
        List<String> names = new ArrayList<>();
        for (Titles.Title title : titles) names.add(title.name());
        return names;
    }

    private final TitleShelves shelves =
            new TitleShelves(
                    List.of(
                            title("Holiday", false, 0, part("h", 0, 0, 1)),
                            title("Film", false, 1999, part("f", 5, 100, 2)),
                            title("Series", true, 0, part("1", 9, 100, 7), part("2", 0, 100, 3)),
                            title("Finished", false, 2001, part("z", 0, 100, 9))));

    @Test
    public void onlyWhatIsRecognizedCountsAsAFilm() {
        assertEquals(List.of("Film", "Finished"), names(shelves.films()));
        assertEquals(List.of("Series"), names(shelves.series()));
    }

    @Test
    public void whatWasSeenLastComesFirst() {
        assertEquals(List.of("Series", "Film"), names(shelves.started()));
    }

    @Test
    public void theSearchIgnoresAccents() {
        TitleShelves found =
                new TitleShelves(List.of(title("Café", false, 2001, part("c", 0, 0, 0))));
        assertEquals(List.of("Café"), names(found.find("cafe")));
        assertEquals(List.of(), names(found.find("tee")));
    }

    @Test
    public void progressIsThatOfTheVideoSeenLast() {
        Titles.Title series = shelves.series().get(0);
        assertEquals("1", TitleShelves.latest(series).uri());
    }
}
