package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.util.*;

public class RangeReaderTest {
    private final byte[] file = sample(600_000);
    private FileServer server;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.files.put("/film", file);
    }

    @After
    public void stop() {
        server.close();
    }

    private RangeReader reader() {
        return new RangeReader(
                new WebContent(new Web(2000, 2000), server.root + "/film", Map.of()), new Task());
    }

    private void check(RangeReader reader, int from, int length) throws Exception {
        byte[] to = new byte[length];
        int end = Math.min(file.length, from + length);
        assertEquals(end - from, reader.read(from, to));
        assertArrayEquals(Arrays.copyOfRange(file, from, end), Arrays.copyOf(to, end - from));
    }

    @Test
    public void readsAnywhereWithFewRequests() throws Exception {
        try (RangeReader reader = reader()) {
            assertEquals(600_000, reader.size());
            check(reader, 0, 1000);
            check(reader, 50_000, 1000);
            assertEquals("Read over", 1, server.requests.size());
            check(reader, 500_000, 1000);
            check(reader, 10, 1000);
            check(reader, 599_990, 1000);
            assertEquals(4, server.requests.size());
            assertEquals(-1, reader.read(600_000, new byte[10]));
        }
    }

    @Test
    public void refusesServersWithoutRanges() throws Exception {
        server.ranges = false;
        fails(Reason.UNSUPPORTED, () -> reader().read(400_000, new byte[10]));
    }
}
