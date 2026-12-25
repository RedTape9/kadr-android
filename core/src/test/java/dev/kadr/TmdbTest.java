package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class TmdbTest {
    private static final String SEARCH =
            "{\"page\":1,\"results\":["
                    + "{\"id\":604,\"title\":\"Matrix Reloaded\",\"original_title\":\"The Matrix Reloaded\",\"release_date\":\"2003-05-15\"},"
                    + "{\"id\":603,\"title\":\"Matrix\",\"original_title\":\"The Matrix\",\"release_date\":\"1999-03-31\",\"vote_average\":8.2,\"poster_path\":\"/abc.jpg\",\"overview\":\"Neo\"}"
                    + "],\"total_results\":2}";
    private static final String DETAILS =
            "{\"id\":603,\"title\":\"Matrix\",\"original_title\":\"The Matrix\",\"release_date\":\"1999-03-31\","
                    + "\"vote_average\":8.2,\"poster_path\":\"/abc.jpg\",\"overview\":\"\",\"imdb_id\":\"tt0133093\","
                    + "\"genres\":[{\"id\":28,\"name\":\"Action\"}],\"credits\":{\"cast\":[{\"name\":\"Keanu Reeves\"},{\"name\":\"Carrie-Anne Moss\"}]},"
                    + "\"videos\":{\"results\":[{\"site\":\"Vimeo\",\"type\":\"Trailer\",\"key\":\"111111\"},{\"site\":\"YouTube\",\"type\":\"Trailer\",\"key\":\"vKQi3bBA1y8\"}]}}";
    private final FakeWeb web = new FakeWeb();
    private String key = "k".repeat(32);
    private final Tmdb tmdb = new Tmdb(web, () -> key);

    @Test
    public void findsAFilmByNameAndYear() throws Exception {
        web.on("/search/movie", 200, SEARCH)
                .on("/movie/603", 200, DETAILS)
                .on("/movie/603?language=en-US", 200, "{\"overview\":\"A hacker\"}");
        MediaWork found =
                Recognizer.find(tmdb, MediaName.parse("The.Matrix.1999.1080p.mkv"), "de-DE");
        assertEquals("Matrix", found.title());
        assertEquals(1999, found.year());
        assertEquals("A hacker", found.plot());
        assertEquals(8.2, found.rating(), .001);
        assertEquals(List.of("Action"), found.genres());
        assertEquals(List.of("Keanu Reeves", "Carrie-Anne Moss"), found.cast());
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", found.poster());
        assertEquals("https://www.youtube.com/watch?v=vKQi3bBA1y8", found.trailer());
        assertEquals("tt0133093", found.imdb());
        String asked = web.requests.get(0).address();
        assertTrue(asked, asked.startsWith("https://api.themoviedb.org/3/search/movie?"));
        assertTrue(asked, asked.contains("query=The%20Matrix&"));
        assertTrue(asked, asked.contains("year=1999"));
        assertTrue(asked, asked.contains("language=de-DE"));
        assertTrue(asked, asked.contains("api_key=" + key));
    }

    @Test
    public void ratherFindsNothingThanSomethingWrong() throws Exception {
        web.on("/search/movie", 200, SEARCH).on("/movie/603", 200, DETAILS);
        assertNull(Recognizer.find(tmdb, MediaName.parse("Urlaub mit Oma.mp4"), "de"));
        assertNull(Recognizer.find(tmdb, MediaName.parse("Matrix (1950).mkv"), "de"));
        int asked = web.requests.size();
        assertNull(Recognizer.find(tmdb, MediaName.parse("VID_20200101_101010.mp4"), "de"));
        assertEquals("Private names stay here", asked, web.requests.size());
    }

    @Test
    public void readsSeriesAndTheirEpisodes() throws Exception {
        web.on("/search/tv", 200, "{\"results\":[{\"id\":70523,\"name\":\"Dark\",\"first_air_date\":\"2017-12-01\"}]}")
                .on("/tv/70523?", 200, "{\"id\":70523,\"name\":\"Dark\",\"overview\":\"Winden\",\"first_air_date\":\"2017-12-01\",\"external_ids\":{\"imdb_id\":\"tt5753856\"}}")
                .on("/tv/70523/season/1", 200, "{\"episodes\":[{\"episode_number\":1,\"name\":\"Geheimnisse\",\"overview\":\"x\",\"still_path\":\"/s.jpg\"},{\"name\":\"?\"}]}");
        MediaWork found = Recognizer.find(tmdb, MediaName.parse("Dark.S01E01.mkv"), "de");
        assertEquals("tt5753856", found.imdb());
        assertEquals(
                List.of(
                        new MediaWork.Episode(
                                1, 1, "Geheimnisse", "x", "https://image.tmdb.org/t/p/w342/s.jpg")),
                tmdb.season(found.ref(), 1, "de"));
    }

    @Test
    public void longKeysGoIntoAHeader() throws Exception {
        key = "e".repeat(200);
        web.on("/search/movie", 200, "{}");
        tmdb.search(MediaWork.Kind.MOVIE, "a&b=c", 0, "de");
        assertEquals("Bearer " + key, web.last().headers().get("Authorization"));
        assertFalse(web.last().address().contains("api_key"));
        assertTrue(web.last().address().contains("query=a%26b%3Dc"));
        assertFalse(web.last().toString().contains(key));
    }

    private void fails(ServiceException.Reason reason, int status, String body) throws Exception {
        web.on("/search/movie", status, body);
        try {
            tmdb.search(MediaWork.Kind.MOVIE, "a", 0, "de");
            fail();
        } catch (ServiceException expected) {
            assertEquals(reason, expected.reason);
        }
    }

    @Test
    public void explainsProblems() throws Exception {
        fails(ServiceException.Reason.KEY, 401, "{\"status_code\":7}");
        fails(ServiceException.Reason.LIMIT, 429, "");
        fails(ServiceException.Reason.SERVER, 500, "<html>");
        fails(ServiceException.Reason.SERVER, 200, "<html>");
        key = "";
        int asked = web.requests.size();
        fails(ServiceException.Reason.KEY, 200, "{}");
        assertEquals(asked, web.requests.size());
    }

    @Test
    public void unexpectedContentCountsAsMissing() throws Exception {
        web.on("/search/movie", 200, "{\"results\":[1,null,{\"id\":\"x\"},{\"id\":5},{\"id\":6,\"title\":\"A\",\"release_date\":null,\"poster_path\":\"//evil.example/x\"}]}");
        List<MediaWork> found = tmdb.search(MediaWork.Kind.MOVIE, "a", 0, "de");
        assertEquals(1, found.size());
        assertEquals("", found.get(0).poster());
        assertEquals(0, found.get(0).year());
    }
}
