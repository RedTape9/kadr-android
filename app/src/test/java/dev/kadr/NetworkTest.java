package dev.kadr;

import static dev.kadr.NetworkFixture.to;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.database.sqlite.SQLiteDatabase;
import android.os.Looper;

import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.net.URL;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NetworkTest {
    private NetworkFixture fixture;
    private Network network;

    @Before
    public void open() throws Exception {
        // The app opens the same file.
        Startup.finish(RuntimeEnvironment.getApplication());
        fixture = new NetworkFixture(RuntimeEnvironment.getApplication());
        network = fixture.network;
        fixture.server.files.put("/dav/film.mkv", new byte[1000]);
        fixture.server.files.put("/dav/film.srt", new byte[10]);
        fixture.server.files.put("/dav/Serie/s1.mkv", new byte[20]);
        fixture.server.files.put("/dav/Serie/tief/s2.mkv", new byte[20]);
    }

    @After
    public void close() {
        fixture.close();
    }

    @Test
    public void savesServerButKeepsTheLoginElsewhere() {
        Server server = fixture.save(fixture.draft(""));
        assertEquals(List.of(server), fixture.servers());
        assertTrue(server.name(), server.name().startsWith("127.0.0.1"));
        assertEquals(List.of("anna\ntopsecret"), List.copyOf(fixture.secrets.values.values()));
        try (var c = fixture.database.getReadableDatabase().rawQuery("SELECT * FROM servers", null)) {
            assertTrue(c.moveToFirst());
            for (int i = 0; i < c.getColumnCount(); i++)
                assertFalse(c.getString(i).contains("topsecret") || c.getString(i).contains("anna"));
        }
        assertEquals(NetworkFixture.LOGIN, fixture.await(r -> network.login(server, to(r))));
        assertEquals(true, fixture.await(r -> network.remove(server, to(r))));
        assertEquals(List.of(), fixture.servers());
        assertTrue(fixture.secrets.values.isEmpty());
        assertEquals(Reason.NOT_FOUND, fixture.await(r -> network.list(server.id(), "", to(r))));
    }

    @Test
    public void serverThatCannotBeReadIsNotSaved() {
        fixture.server.authorization = "other";
        assertEquals(
                Reason.UNAUTHORIZED, fixture.await(r -> network.save(fixture.draft("X"), to(r))));
        assertEquals(List.of(), fixture.servers());
        assertTrue(fixture.secrets.values.isEmpty());
    }

    @Test
    public void changedServerKeepsItsVideos() {
        Server server = fixture.save(fixture.draft("X"));
        ServerDraft change =
                new ServerDraft(server.id(), server.kind(), "Y", server.address(), new Login("b", "c"));
        assertEquals(server.id(), fixture.save(change).id());
        assertEquals(1, fixture.servers().size());
        assertEquals("Y", fixture.servers().get(0).name());
        assertEquals(new Login("b", "c"), fixture.await(r -> network.login(server, to(r))));
    }

    @Test
    public void scansFoldersForVideos() {
        Server server = fixture.save(fixture.draft("X"));
        Object found = fixture.await(r -> network.scan(server.id(), "", to(r)));
        String base = "kadr://" + server.id() + "/";
        assertEquals(
                Map.of(
                        base + "film.mkv", "film.mkv",
                        base + "Serie%2Fs1.mkv", "s1.mkv",
                        base + "Serie%2Ftief%2Fs2.mkv", "s2.mkv"),
                found);
    }

    @Test
    public void addressForTheEngineHoldsNoLogin() throws Exception {
        Server server = fixture.save(fixture.draft("X"));
        var video = new SourceAddress(server.id(), "film.mkv");
        var playable = (Network.Playable) fixture.await(r -> network.locate(video, to(r)));
        assertTrue(playable.address(), playable.address().matches("http://127.*/film\\.mkv"));
        assertTrue(playable.access().login().empty());
        assertEquals(1, playable.access().subtitles().size());
        try (var in = new URL(playable.address()).openStream()) {
            assertEquals(1000, in.readAllBytes().length);
        }
    }

    @Test
    public void sharesAreOpenedByTheEngineItself() {
        fixture.shares.put(
                "smb://nas/a/", List.of(new ShareSource.Item("smb://nas/a//x.mkv", "x.mkv", false)));
        Server server =
                fixture.save(new ServerDraft(ServerKind.SMB, "", "nas/a", NetworkFixture.LOGIN));
        var video = new SourceAddress(server.id(), "x.mkv");
        assertEquals(
                new Network.Playable(
                        "smb://nas/a/x.mkv", new Access(NetworkFixture.LOGIN, List.of()), null),
                fixture.await(r -> network.locate(video, to(r))));
    }

    @Test
    public void engineWaitsForTheAddress() {
        Server server = fixture.save(fixture.draft("X"));
        Library library = ((Kadr) RuntimeEnvironment.getApplication()).library;
        List<String> events = new ArrayList<>();
        FakeVideoEngine engine =
                new FakeVideoEngine(
                        new MediaEngine.Listener() {
                            public void playing() {}

                            public void paused() {}

                            public void ended() {}

                            public void failed(Failure cause) {}
                        }) {
                    @Override
                    public void load(String uri, long offset, MediaOptions options) {
                        events.add(uri + " " + offset);
                        super.load(uri, offset, options);
                    }

                    @Override
                    public void access(Access access) {
                        events.add("subtitles " + access.subtitles().size());
                    }
                };
        List<Failure> failures = new ArrayList<>();
        SourceEngine wrapped =
                new SourceEngine(
                        engine,
                        network,
                        library,
                        new MediaEngine.Listener() {
                            public void playing() {}

                            public void paused() {}

                            public void ended() {}

                            public void failed(Failure cause) {
                                failures.add(cause);
                            }
                        },
                        () -> true);
        String film = "kadr://" + server.id() + "/film.mkv";
        network.remember(Map.of(film, "Film"));
        wrapped.load(film, 700, MediaOptions.DEFAULT);
        assertEquals(-1, wrapped.position());
        assertFalse(wrapped.playing());
        assertEquals(List.of(), events);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Film", library.get(film).title());
        assertEquals("subtitles 1", events.get(0));
        assertTrue(events.get(1), events.get(1).matches("http://.*/film\\.mkv 700"));
        wrapped.load(film, 0, MediaOptions.DEFAULT);
        wrapped.load("http://h/other", 5, MediaOptions.DEFAULT);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Only the last one is opened", "http://h/other 5", events.get(events.size() - 1));
        wrapped.load("kadr://5/film.mkv", 0, MediaOptions.DEFAULT);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(Failure.NOT_FOUND), failures);
    }

    @Test
    public void continuesWhereAnotherDeviceStopped() {
        MediaServerFake media = new MediaServerFake(fixture.server);
        media.position = 90_000;
        Server server = fixture.save(media.draft(fixture.server));
        List<Long> starts = new ArrayList<>();
        MediaEngine.Listener listener =
                new MediaEngine.Listener() {
                    public void playing() {}

                    public void paused() {}

                    public void ended() {}

                    public void failed(Failure cause) {}
                };
        FakeVideoEngine engine =
                new FakeVideoEngine(listener) {
                    @Override
                    public void load(String uri, long offset, MediaOptions options) {
                        starts.add(offset);
                    }
                };
        Startup.finish(RuntimeEnvironment.getApplication());
        boolean[] resumes = {true};
        SourceEngine wrapped =
                new SourceEngine(
                        engine,
                        network,
                        ((Kadr) RuntimeEnvironment.getApplication()).library,
                        listener,
                        () -> resumes[0]);
        String film = new SourceAddress(server.id(), "a1").toString();
        wrapped.load(film, 1000, MediaOptions.DEFAULT);
        shadowOf(Looper.getMainLooper()).idle();
        wrapped.load(film, 95_000, MediaOptions.DEFAULT);
        shadowOf(Looper.getMainLooper()).idle();
        wrapped.load("http://h/x", 0, MediaOptions.DEFAULT);
        resumes[0] = false;
        wrapped.load(film, 0, MediaOptions.DEFAULT);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("A reconnection stays where it was", List.of(90_000L, 95_000L, 0L, 0L), starts);
    }

    @Test
    public void upgradeKeepsWhatVersionThreeHad() {
        fixture.database.close();
        var context = RuntimeEnvironment.getApplication();
        context.deleteDatabase("old.db");
        try (SQLiteDatabase old =
                context.openOrCreateDatabase("old.db", 0, null)) {
            for (int version = 1; version <= 3; version++) Database.migrate(old, version);
            old.execSQL("INSERT INTO playlists (name) VALUES ('P')");
            for (int version = 4; version <= Database.VERSION; version++) Database.migrate(old, version);
            old.execSQL("INSERT INTO servers VALUES (1, 'SMB', 'n', 'a')");
            old.execSQL("INSERT INTO servers VALUES (2, 'FUTURE', 'n', 'a')");
            assertEquals(1, new NetworkServers(old, fixture.secrets).list().size());
            try (var c = old.rawQuery("SELECT name FROM playlists", null)) {
                assertTrue(c.moveToFirst());
            }
        }
    }
}
