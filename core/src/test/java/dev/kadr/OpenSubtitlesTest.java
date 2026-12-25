package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.OpenSubtitles.*;

import org.junit.Test;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

public class OpenSubtitlesTest {
    private static final String ROOT = "https://api.opensubtitles.com/api/v1";

    static String item(long id, String name, String more) {
        return "{\"id\":\"9\",\"type\":\"subtitle\",\"attributes\":{\"language\":\"de\",\"release\":\"" + name + "\","
                + more + "\"files\":[{\"file_id\":" + id + ",\"cd_number\":1,\"file_name\":\"x.srt\"}]}}";
    }

    private final FakeWeb web = new FakeWeb();
    private final OpenSubtitles service = new OpenSubtitles(web, "KEY");

    @Test
    public void hashesSizeAndBothEnds() throws IOException {
        byte[] file = new byte[3 * FileHash.PART];
        FileHash.Reader reader = (at, to) -> System.arraycopy(file, (int) at, to, 0, to.length);
        assertEquals("0000000000030000", FileHash.of(file.length, reader));
        file[0] = 1;
        file[9] = 2;
        file[FileHash.PART + 5] = 99; // in the middle, which does not count
        file[file.length - 1] = (byte) 0xff;
        // Little endian: 1 + 2·256 at the start, 0xff in the highest byte at the end.
        assertEquals("ff00000000030201", FileHash.of(file.length, reader));
        file[file.length - 9] = 2;
        assertEquals("The sum overflows", "0100000000030201", FileHash.of(file.length, reader));
        assertEquals("", FileHash.of(100, reader));
    }

    @Test
    public void exactMatchesComeFirstThenRatingAndMachinesLast() throws IOException {
        web.on(
                "GET " + ROOT + "/subtitles?",
                200,
                "{\"total_count\":5,\"data\":["
                        + item(1, "Good", "\"ratings\":9.5,\"download_count\":10,")
                        + "," + item(2, "Exact", "\"moviehash_match\":true,\"ratings\":0,\"fps\":23.976,\"hearing_impaired\":true,")
                        + "," + item(3, "Robot", "\"ratings\":10,\"ai_translated\":true,")
                        + "," + item(4, "Fine", "\"ratings\":7,\"foreign_parts_only\":true,")
                        + ",{\"attributes\":{\"files\":[{\"file_id\":5},{\"file_id\":6}]}},7]}");
        List<Found> found =
                service.search(new Query("8e245d9679d31e12", "The Matrix", 1999, 0, 0, 0, List.of("de", "en")));
        assertEquals(
                List.of("Exact", "Good", "Fine", "Robot"),
                found.stream().map(Found::name).collect(Collectors.toList()));
        assertTrue(found.get(0).hearing());
        assertEquals(23.976, found.get(0).frames(), 0);
        assertTrue(found.get(2).forced());
        assertEquals(
                ROOT + "/subtitles?languages=de%2Cen&moviehash=8e245d9679d31e12&query=the%20matrix&year=1999",
                web.last().address());
        assertEquals("KEY", web.last().headers().get("Api-Key"));
        assertTrue(web.last().headers().get("User-Agent").startsWith("Kadr"));
    }

    @Test
    public void episodesAreAskedForByTheirSeries() throws IOException {
        web.on("/subtitles", 200, "{}");
        service.search(new Query("", "Dark", 2017, 70523, 1, 2, List.of("pt", "zh")));
        assertEquals(
                ROOT + "/subtitles?episode_number=2&languages=pt-pt%2Czh-cn&parent_tmdb_id=70523&season_number=1",
                web.last().address());
        service.search(new Query("", "Dark", 2017, 0, 1, 2, List.of("pt-BR")));
        assertEquals(
                ROOT + "/subtitles?episode_number=2&languages=pt-br&query=dark&season_number=1",
                web.last().address());
    }

    @Test
    public void signsInAndDownloads() throws IOException {
        web.on("/login", 200, "{\"user\":{\"allowed_downloads\":20},\"base_url\":\"vip-api.opensubtitles.com\",\"token\":\"T\",\"status\":200}")
                .on("POST https://vip-api.opensubtitles.com/api/v1/download", 200, "{\"link\":\"https://www.opensubtitles.com/download/x\",\"remaining\":19,\"reset_time\":\"7 hours\"}")
                .on("GET https://vip-api.opensubtitles.com/api/v1/infos/user", 200, "{\"data\":{\"remaining_downloads\":18}}");
        String typed = UUID.randomUUID().toString();
        Login login = service.login("me", typed);
        assertEquals(Set.of("me", typed), new HashSet<>(Json.map(Json.read(web.last().body())).values()));
        assertEquals(20, login.daily());
        Download download = service.download(login, 7);
        assertEquals(19, download.remaining());
        assertEquals("7 hours", download.reset());
        assertEquals("Bearer T", web.last().headers().get("Authorization"));
        assertEquals("{\"file_id\":7}", web.last().body());
        assertEquals(18, service.remaining(login));
        assertFalse((login + "" + download).contains("T") && login.toString().contains("vip"));
    }

    @Test
    public void aForgedServerNeverGetsTheKey() throws IOException {
        for (String host : List.of("evil.example", "opensubtitles.com.evil.example", "a@evil.example", "")) {
            web.on("/login", 200, "{\"base_url\":\"" + host + "\",\"token\":\"T\"}");
            assertEquals("api.opensubtitles.com", service.login("me", "x").host());
        }
    }

    private void fails(int status, ServiceException.Reason reason, boolean download) throws IOException {
        web.on("/subtitles", status, "{}").on("/download", status, "{}");
        try {
            if (download) service.download(new Login("T", "api.opensubtitles.com", 5), 1);
            else service.search(new Query("", "a", 0, 0, 0, 0, List.of("de")));
            fail();
        } catch (ServiceException expected) {
            assertEquals(reason, expected.reason);
        }
    }

    @Test
    public void explainsProblems() throws IOException {
        fails(401, ServiceException.Reason.KEY, false);
        fails(403, ServiceException.Reason.KEY, false);
        fails(429, ServiceException.Reason.LIMIT, false);
        fails(503, ServiceException.Reason.SERVER, false);
        fails(401, ServiceException.Reason.LOGIN, true);
        fails(406, ServiceException.Reason.LIMIT, true);
        fails(200, ServiceException.Reason.LIMIT, true);
    }
}
