package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.util.*;

public class WebDavSourceTest {
    private static final Login LOGIN = new Login("anna", "a:b@/ä");
    private FileServer server;
    private WebDavSource source;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.authorization = WebDavSource.basic(LOGIN);
        source = new WebDavSource(new Web(2000, 2000), server.root + "/dav", LOGIN);
    }

    @After
    public void stop() {
        server.close();
    }

    private static String response(String href, boolean folder, String size) {
        return "<D:response><D:href>" + href + "</D:href><D:propstat><D:prop><lp1:resourcetype>"
                + (folder ? "<D:collection/>" : "")
                + "</lp1:resourcetype><lp1:getcontentlength>" + size
                + "</lp1:getcontentlength></D:prop></D:propstat></D:response>";
    }

    private void folder(String path, String... responses) {
        FileServer.Handler before = server.handler;
        String body =
                "<?xml version=\"1.0\"?><D:multistatus xmlns:D=\"DAV:\">" + String.join("", responses)
                        + "</D:multistatus>";
        server.handler =
                request ->
                        request.method().equals("PROPFIND") && request.path().equals(path)
                                ? FileServer.Answer.text(207, body)
                                : before.answer(request);
    }

    @Test
    public void listsFoldersFirstAndIgnoresForeignEntries() throws Exception {
        folder(
                "/dav/",
                response("/dav/", true, ""),
                response("/dav/Folge%2010.mkv", false, "10"),
                response("/dav/Folge%202.mkv", false, "2"),
                response(server.root + "/dav/Gr%c3%b6%c3%9fe%20&amp;%20mehr/", true, ""),
                response("/dav/.hidden.mkv", false, "1"),
                response("/dav/%2e%2e/", true, ""),
                response("/dav/a/deeper.mkv", false, "1"),
                response("/etc/passwd.mkv", false, "1"));
        List<Entry> entries = source.list(Source.ROOT, new Task());
        assertEquals(List.of("Größe & mehr", "Folge 2.mkv", "Folge 10.mkv"), titles(entries));
        assertEquals(new Entry("Folge%202.mkv", "Folge 2.mkv", Entry.Kind.VIDEO, 2), entries.get(1));
        assertTrue(entries.get(0).folder());
        FileServer.Request request = server.requests.get(0);
        assertEquals("1", request.headers().getFirst("Depth"));
        folder("/dav/Gr%C3%B6%C3%9Fe%20%26%20mehr/", response("/dav/Größe%20&amp;%20mehr/x.avi", false, "3"));
        assertEquals(List.of("x.avi"), titles(source.list(entries.get(0).id(), new Task())));
    }

    @Test
    public void findsVideoWithItsSubtitles() throws Exception {
        folder(
                "/dav/",
                response("/dav/film.mkv", false, "3"),
                response("/dav/film.de.srt", false, "3"),
                response("/dav/Film.srt", false, "3"),
                response("/dav/film2.srt", false, "3"));
        server.files.put("/dav/film.mkv", sample(5000));
        Location location = source.locate("film.mkv", new Task());
        assertEquals("", location.address());
        assertEquals(
                List.of("Film.srt", "film.de.srt"), location.subtitles().stream().map(Location::name).toList());
        try (Content.Part part = location.content().open(4000, new Task())) {
            assertEquals(4000, part.from());
            assertEquals(5000, part.size());
            assertArrayEquals(Arrays.copyOfRange(sample(5000), 4000, 5000), part.in().readAllBytes());
        }
    }

    @Test
    public void explainsFailures() throws Exception {
        fails(Reason.NOT_FOUND, () -> source.list("missing/", new Task()));
        folder("/dav/", "<!ENTITY");
        fails(Reason.WRONG_FORMAT, () -> source.list("", new Task()));
        server.authorization = "other";
        fails(Reason.UNAUTHORIZED, () -> source.list("", new Task()));
        assertFalse(
                assertThrows(SourceException.class, () -> source.list("", new Task()))
                        .toString().contains("127"));
        Task cancelled = new Task();
        cancelled.cancel();
        fails(Reason.CANCELLED, () -> source.list("", cancelled));
        server.close();
        fails(Reason.UNREACHABLE, () -> source.list("", new Task()));
        fails(Reason.INVALID_ADDRESS, () -> new WebDavSource(new Web(), "file:///etc", Login.NONE));
        fails(Reason.INVALID_ADDRESS, () -> new WebDavSource(new Web(), "http://u:p@h/", Login.NONE));
    }

    @Test
    public void entitiesOfADocumentTypeStayUnknown() throws Exception {
        server.handler =
                request ->
                        FileServer.Answer.text(
                                207,
                                "<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><D:multistatus>"
                                        + response("/dav/&e;.mkv", false, "1") + "</D:multistatus>");
        assertEquals(List.of("&e;.mkv"), titles(source.list("", new Task())));
    }

    @Test
    public void loginIsNotSentToOtherServers() throws Exception {
        try (FileServer other = new FileServer()) {
            other.files.put("/x.mkv", sample(10));
            server.handler =
                    request ->
                            request.method().equals("GET") || request.method().equals("PROPFIND")
                                    ? FileServer.Answer.text(302, other.root + "/x.mkv")
                                    : null;
            try (Content.Part part = source.file("x.mkv").content().open(3, new Task())) {
                assertEquals(3, part.from());
            }
            fails(Reason.NOT_FOUND, () -> {
                other.files.clear();
                source.list("", new Task());
            });
            for (FileServer.Request request : other.requests)
                assertNull(request.headers().getFirst("Authorization"));
        }
    }
}
