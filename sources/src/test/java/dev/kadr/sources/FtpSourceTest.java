package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.util.*;

public class FtpSourceTest {
    private FtpServer server;

    @Before
    public void start() throws Exception {
        server = new FtpServer();
    }

    @After
    public void stop() throws Exception {
        server.close();
    }

    private FtpSource source(String password) {
        return new FtpSource("127.0.0.1", server.port, false, "", new Login("anna", password));
    }

    @Test
    public void readsBothKindsOfListings() throws Exception {
        server.listing =
                "total 3\r\n"
                        + "drwxr-xr-x    2 0        0            4096 Dec 25 00:04 Größe & mehr\r\n"
                        + "-rw-r--r--    1 0        0         1958489 Dec 25  2024 Film  zwei.mkv\r\n"
                        + "lrwxrwxrwx    1 0        0               5 Dec 25  2024 Link -> /x\r\n"
                        + "01-31-24  08:15PM       <DIR>          Windows\r\n"
                        + "01-31-24  08:15PM            12,3 broken\r\n"
                        + "drwxr-xr-x    2 0        0            4096 Dec 25 00:04 ..\r\n";
        List<Entry> classic = source("right").list("", new Task());
        assertEquals(List.of("Größe & mehr", "Link", "Windows", "Film  zwei.mkv"), titles(classic));
        assertEquals(1958489, classic.get(3).size());
        server.facts =
                "type=cdir;modify=20240101; .\r\nType=dir;modify=20240101; Serien\r\n"
                        + "type=file;size=77;modify=20240101; a b.mp4\r\n";
        List<Entry> precise = source("right").list("Gr%C3%B6%C3%9Fe%20%26%20mehr/", new Task());
        assertEquals("Gr%C3%B6%C3%9Fe%20%26%20mehr/a%20b.mp4", precise.get(1).id());
        assertEquals(77, precise.get(1).size());
        assertTrue(server.commands.contains("CWD Größe & mehr/"));
    }

    @Test
    public void startsInTheMiddleWhereTheServerCan() throws Exception {
        byte[] file = sample(100_000);
        server.files.put("a b.mkv", file);
        Location location = source("right").locate("a%20b.mkv", new Task());
        try (Content.Part part = location.content().open(99_000, new Task())) {
            assertEquals(99_000, part.from());
            assertEquals(100_000, part.size());
            assertArrayEquals(Arrays.copyOfRange(file, 99_000, 100_000), part.in().readAllBytes());
        }
        server.restarts = server.extended = false;
        try (Content.Part part = location.content().open(99_000, new Task())) {
            assertEquals(0, part.from());
            assertArrayEquals(file, part.in().readAllBytes());
        }
    }

    @Test
    public void explainsFailures() {
        fails(Reason.UNAUTHORIZED, () -> source("wrong").list("", new Task()));
        fails(Reason.NOT_FOUND, () -> source("right").list("missing/", new Task()));
        fails(Reason.NOT_FOUND, () -> source("right").file("x.mkv").content().open(0, new Task()));
        fails(Reason.INVALID_ADDRESS, () -> source("right").list("a%0D%0ADELE%20b/", new Task()));
        assertFalse(server.commands.toString().contains("DELE"));
    }
}
