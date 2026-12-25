package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.MediaWork.Kind;
import dev.kadr.Trakt.*;

import org.junit.Test;

import java.io.IOException;
import java.util.*;

public class TraktTest {
    private static final Item MATRIX = new Item(Kind.MOVIE, "The Matrix", 1999, 603, "tt0133093", 0, 0);
    private static final Item DARK = new Item(Kind.SERIES, "Dark", 2017, 70523, "", 1, 2);
    private static final Access ACCESS = new Access("T", "R", 1);
    private final FakeWeb web = new FakeWeb();
    private final Trakt trakt = new Trakt(web, new Client("ID", "S"));

    @Test
    public void signsInWithACodeOnAnotherDevice() throws IOException {
        web.on("/oauth/device/code", 200, "{\"device_code\":\"D\",\"user_code\":\"ABCD1234\",\"verification_url\":\"https://trakt.tv/activate\",\"expires_in\":600,\"interval\":5}")
                .on("/oauth/device/token", 400, "");
        Code code = trakt.code();
        assertEquals(new Code("D", "ABCD1234", "https://trakt.tv/activate", 600, 5), code);
        assertEquals("2", web.last().headers().get("trakt-api-version"));
        assertEquals("ID", web.last().headers().get("trakt-api-key"));
        assertNull("Nobody has typed it yet", trakt.poll(code, 0));
        web.on("/oauth/device/token", 200, "{\"access_token\":\"T\",\"refresh_token\":\"R\",\"expires_in\":7200}");
        assertEquals(new Access("T", "R", 7_200_100), trakt.poll(code, 100));
        assertEquals("{\"code\":\"D\",\"client_id\":\"ID\",\"client_secret\":\"S\"}", web.last().body());
        for (int refused : new int[] {404, 409, 410, 418}) {
            web.on("/oauth/device/token", refused, "");
            fails(ServiceException.Reason.LOGIN, () -> trakt.poll(code, 0));
        }
        web.on("/oauth/device/token", 429, "");
        fails(ServiceException.Reason.LIMIT, () -> trakt.poll(code, 0));
    }

    private interface Action {
        void run() throws IOException;
    }

    private static void fails(ServiceException.Reason reason, Action action) throws IOException {
        try {
            action.run();
            fail();
        } catch (ServiceException expected) {
            assertEquals(reason, expected.reason);
        }
    }

    @Test
    public void aForgedAddressIsNotShown() throws IOException {
        web.on("/oauth/device/code", 200, "{\"device_code\":\"D\",\"user_code\":\"A\",\"verification_url\":\"https://trakt.tv.evil.example/\"}");
        assertEquals("https://trakt.tv/activate", trakt.code().address());
        web.on("/oauth/device/code", 200, "{}");
        fails(ServiceException.Reason.SERVER, trakt::code);
        web.on("/oauth/device/code", 403, "{}");
        fails(ServiceException.Reason.KEY, trakt::code);
    }

    @Test
    public void renewsItsAccess() throws IOException {
        web.on("/oauth/token", 200, "{\"access_token\":\"N\",\"refresh_token\":\"M\",\"expires_in\":7776000}");
        assertEquals("N", trakt.refresh(ACCESS, 0).token());
        assertTrue(web.last().body().contains("\"grant_type\":\"refresh_token\""));
        web.on("/oauth/token", 400, "{}");
        fails(ServiceException.Reason.LOGIN, () -> trakt.refresh(ACCESS, 0));
    }

    @Test
    public void reportsWhatWasWatched() throws IOException {
        web.on("/sync/history", 201, "{}").on("/scrobble/pause", 201, "{}");
        trakt.addWatched(ACCESS, List.of(new Watched(MATRIX, 0), new Watched(DARK, 1000)));
        assertEquals(
                "{\"movies\":[{\"title\":\"The Matrix\",\"year\":1999,\"ids\":{\"tmdb\":603,\"imdb\":\"tt0133093\"},\"watched_at\":\"1970-01-01T00:00:00Z\"}],"
                        + "\"shows\":[{\"title\":\"Dark\",\"year\":2017,\"ids\":{\"tmdb\":70523},\"seasons\":[{\"number\":1,\"episodes\":[{\"number\":2,\"watched_at\":\"1970-01-01T00:00:01Z\"}]}]}]}",
                web.last().body());
        assertEquals("Bearer T", web.last().headers().get("Authorization"));
        trakt.pause(ACCESS, DARK, 33.3333);
        assertEquals(
                "{\"show\":{\"title\":\"Dark\",\"year\":2017,\"ids\":{\"tmdb\":70523}},\"episode\":{\"season\":1,\"number\":2},\"progress\":33.33}",
                web.last().body());
    }

    @Test
    public void readsWhatWasWatchedElsewhere() throws IOException {
        web.on("/sync/watched/movies", 200, "[{\"last_watched_at\":\"1970-01-01T00:00:05.000Z\",\"movie\":{\"title\":\"The Matrix\",\"year\":1999,\"ids\":{\"tmdb\":603,\"imdb\":\"tt0133093\"}}},3]")
                .on("/sync/watched/shows", 200, "[{\"show\":{\"title\":\"Dark\",\"year\":2017,\"ids\":{\"tmdb\":70523,\"imdb\":null}},\"seasons\":[{\"number\":1,\"episodes\":[{\"number\":2,\"last_watched_at\":\"damaged\"}]}]}]")
                .on("/sync/playback", 200, "[{\"progress\":40.5,\"paused_at\":\"1970-01-01T00:00:09.000Z\",\"type\":\"episode\",\"episode\":{\"season\":1,\"number\":2},\"show\":{\"title\":\"Dark\",\"year\":2017,\"ids\":{\"tmdb\":70523}}},{\"type\":\"movie\"}]");
        List<Watched> watched = trakt.watched(ACCESS);
        assertEquals(new Watched(MATRIX, 5000), watched.get(0));
        assertEquals(new Watched(DARK, 0), watched.get(watched.size() - 1));
        assertEquals(List.of(new Paused(DARK, 40.5, 9000)), trakt.paused(ACCESS));
        web.on("/sync/playback", 401, "");
        fails(ServiceException.Reason.LOGIN, () -> trakt.paused(ACCESS));
        web.on("/sync/playback", 200, "<html>");
        fails(ServiceException.Reason.SERVER, () -> trakt.paused(ACCESS));
    }

    private static Reconciliation.Local local(String uri, Item item, long watched, double position, long time) {
        return new Reconciliation.Local(uri, item, watched, position, time);
    }

    @Test
    public void eachSideLearnsWhatItLacks() {
        Item other = new Item(Kind.MOVIE, "Other", 2000, 0, "", 0, 0);
        Item nameless = new Item(Kind.MOVIE, "Heimvideo", 0, 0, "", 0, 0);
        Reconciliation.Changes changes =
                Reconciliation.compare(
                        List.of(
                                local("matrix", new Item(Kind.MOVIE, "matrix", 0, 603, "", 0, 0), 0, 0, 0),
                                local("other", other, 50, 0, 60),
                                local("other copy", other, 50, 0, 60),
                                local("private", nameless, 50, 0, 60),
                                local("dark", DARK, 0, 10, 100),
                                local("dark, newer here", DARK, 0, 10, 300)),
                        List.of(new Watched(MATRIX, 5)),
                        List.of(new Paused(DARK, 40, 200), new Paused(other, 0, 900)));
        assertEquals(Set.of("matrix"), changes.finished());
        assertEquals(List.of(new Watched(other, 50)), changes.upload());
        assertEquals(Map.of("dark", 40.0), changes.positions());
    }

    @Test
    public void secretsStayOutOfTexts() {
        assertEquals("Client Access", new Client("ID", "S") + " " + ACCESS);
    }
}
