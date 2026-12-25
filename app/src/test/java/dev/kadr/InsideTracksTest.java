package dev.kadr;

import static org.junit.Assert.*;

import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.io.InputStream;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class InsideTracksTest {
    private final Kadr app = (Kadr) RuntimeEnvironment.getApplication();
    private NetworkFixture fixture;
    private byte[] film;
    private String address;

    @Before
    public void open() throws Exception {
        Startup.finish(app);
        fixture = new NetworkFixture(app);
        app.network = fixture.network;
        try (InputStream in = FakeEngine.class.getResourceAsStream("/text.mkv")) {
            film = in.readAllBytes();
        }
        fixture.server.files.put("/dav/film.mkv", film);
        Server saved = fixture.save(fixture.draft("NAS"));
        address = new SourceAddress(saved.id(), "film.mkv").toString();
    }

    @After
    public void close() {
        fixture.close();
    }

    private List<String> texts() {
        List<Captions> found = new ArrayList<>();
        InsideTracks.read(app, address, 0, 0, () -> true, found::add);
        return found.isEmpty()
                ? List.of()
                : found.get(found.size() - 1).cues().stream().map(Cue::text).toList();
    }

    @Test
    public void filesOnServersAreReadInPieces() {
        assertTrue(InsideTracks.possible(address));
        assertEquals(
                List.of(true, true),
                InsideTracks.list(app, address).stream().map(TextTracks.Info::text).toList());
        assertEquals(List.of("Hallo Größe", "Zweite Zeile\nund mehr", "Spät"), texts());
    }

    @Test
    public void nobodySearchesAWholeFileOnAServer() {
        for (int i = 0; i < film.length - 3; i++)
            if (film[i] == 0x1C && film[i + 1] == 0x53 && (film[i + 2] & 0xff) == 0xBB) film[i + 3]++;
        assertEquals(
                List.of(false, false),
                InsideTracks.list(app, address).stream().map(TextTracks.Info::text).toList());
    }

    @Test
    public void streamsAreLeftToTheEngine() {
        assertFalse(InsideTracks.possible("http://tv.example/film.mkv"));
    }
}
