package dev.kadr;

import static dev.kadr.NetworkFixture.to;
import static org.junit.Assert.*;

import dev.kadr.sources.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ServerProgressTest {
    private NetworkFixture fixture;
    private MediaServerFake server;
    private Library library;
    private String film;
    private SourceAddress address;

    @Before
    public void open() throws Exception {
        Startup.finish(RuntimeEnvironment.getApplication());
        fixture = new NetworkFixture(RuntimeEnvironment.getApplication());
        server = new MediaServerFake(fixture.server);
        Server saved = fixture.save(server.draft(fixture.server));
        address = new SourceAddress(saved.id(), "a1");
        film = address.toString();
        Library.Store nothing =
                new Library.Store() {
                    public void upsert(Collection<Video> videos) {}

                    public void mark(String uri, long time, boolean set) {}

                    public void delete(String uri) {}
                };
        ProgressReports reports = new ProgressReports(nothing, fixture.network::report);
        library = new Library(reports);
        Video known = new Video(film, "F", 5000, 100_000, false, List.of(), 1);
        reports.known(List.of(known));
        library.load(List.of(known));
    }

    @After
    public void close() {
        fixture.close();
    }

    private static String report(long position, boolean finished) {
        return "{\"PlaybackPositionTicks\":" + position * 10_000 + ",\"Played\":" + finished + "}";
    }

    private Network.Playable locate() {
        return (Network.Playable) fixture.await(r -> fixture.network.locate(address, to(r)));
    }

    @Test
    public void keepsATokenInsteadOfThePassword() {
        assertEquals(List.of("u1\ntoken"), List.copyOf(fixture.secrets.values.values()));
        Server saved = fixture.servers().get(0);
        fixture.await(r -> fixture.network.remove(saved, to(r)));
        assertEquals(List.of("logout"), server.reports);
    }

    @Test
    public void tellsTheServerWhatWasWatched() {
        library.star(film);
        library.progress(film, 5000, 100_000);
        assertEquals("Nothing new", List.of(), server.reports);
        library.progress(film, 60_000, 100_000);
        library.progress(film, 0, 100_000);
        assertEquals("From the start again", report(0, false), server.reports.get(1));
        library.progress(film, 95_000, 100_000);
        library.progress(film, 0, 100_000);
        assertEquals("Watched to the end", report(0, true), server.reports.get(3));
        library.add("http://h/x", "X");
        library.progress("http://h/x", 5, 10);
        assertEquals(4, server.reports.size());
    }

    @Test
    public void sendsLaterWhatCouldNotBeSentAtOnce() {
        server.position = 30_000;
        assertEquals(new Entry.Progress(30_000, false), locate().progress());
        library.progress(film, 40_000, 100_000);
        server.silent = true;
        library.progress(film, 50_000, 100_000);
        library.progress(film, 60_000, 100_000);
        assertEquals(1, server.reports.size());
        server.silent = false;
        assertNull("This device knows better", locate().progress());
        library.progress(film, 70_000, 100_000);
        assertEquals(List.of(report(40_000, false), report(70_000, false)), server.reports);
        assertNotNull(locate().progress());
    }
}
