package dev.kadr.sources;

import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.nio.charset.StandardCharsets;

public class WebDavFileTest {
    private static final Login LOGIN = new Login("anna", "a:b@/ä");
    private static final String PATH = "/dav/kadr-sync.json";
    private FileServer server;
    private WebDavFile file;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.authorization = WebDavSource.basic(LOGIN);
        file = new WebDavFile(new Web(2000, 2000), server.root + "/dav", LOGIN, "kadr-sync.json");
        server.handler = this::put;
    }

    @After
    public void stop() {
        server.close();
    }

    /** What a server that knows versions does. */
    private FileServer.Answer put(FileServer.Request request) {
        if (!request.method().equals("PUT")) return null;
        byte[] present = server.files.get(request.path());
        String match = request.header("If-Match"), none = request.header("If-None-Match");
        boolean fits =
                (match == null || present != null && match.equals(server.version))
                        && (none == null || present == null);
        if (!fits) return FileServer.Answer.text(412, "");
        server.files.put(request.path(), request.body().getBytes(StandardCharsets.UTF_8));
        server.version = "\"" + System.nanoTime() + "\"";
        return FileServer.Answer.text(201, "");
    }

    @Test
    public void writesAndReadsAgain() throws Exception {
        assertNull(file.read(new Task()));
        assertTrue(file.write("Grüße", null, new Task()));
        WebDavFile.Copy copy = file.read(new Task());
        assertEquals("Grüße", copy.text());
        assertTrue(file.write("neu", copy, new Task()));
        assertEquals("neu", file.read(new Task()).text());
        assertTrue(server.files.containsKey(PATH));
    }

    @Test
    public void neverOverwritesWhatSomebodyElseHasWritten() throws Exception {
        assertTrue(file.write("1", null, new Task()));
        assertFalse(file.write("2", null, new Task()));
        WebDavFile.Copy old = file.read(new Task());
        assertTrue(file.write("3", old, new Task()));
        assertFalse(file.write("4", old, new Task()));
        assertEquals("3", file.read(new Task()).text());
    }

    @Test
    public void comparesWhereThereAreNoVersions() throws Exception {
        file.write("1", null, new Task());
        server.version = "W/\"1\"";
        WebDavFile.Copy weak = file.read(new Task());
        server.files.put(PATH, "2".getBytes(StandardCharsets.UTF_8));
        assertFalse(file.write("3", weak, new Task()));
        server.version = "W/\"1\"";
        assertTrue(file.write("3", file.read(new Task()), new Task()));
    }

    @Test
    public void failuresHaveAReason() throws Exception {
        server.authorization = "x";
        assertEquals(
                Reason.UNAUTHORIZED,
                assertThrows(SourceException.class, () -> file.read(new Task())).reason());
        assertThrows(SourceException.class, () -> file.write("1", null, new Task()));
        server.authorization = null;
        server.handler =
                request ->
                        request.method().equals("PUT") ? FileServer.Answer.text(507, "") : null;
        assertThrows(SourceException.class, () -> file.write("1", null, new Task()));
    }
}
