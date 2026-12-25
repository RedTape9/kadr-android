package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.io.*;
import java.util.*;

public class TransferTest {
    private final byte[] file = sample(500_000);
    private final List<Long> pauses = new ArrayList<>();
    private final Memory memory = new Memory();
    private FileServer server;
    private String version = "";

    private static final class Memory implements Transfer.Target {
        byte[] bytes = new byte[0];
        long free = 1L << 40;
        boolean broken;

        public long size() {
            return bytes.length;
        }

        public long free() {
            return free;
        }

        public OutputStream append(long position) {
            bytes = Arrays.copyOf(bytes, (int) position);
            return new OutputStream() {
                public void write(int b) {
                    throw new AssertionError("Slow");
                }

                public void write(byte[] from, int start, int length) throws IOException {
                    if (broken) throw new IOException("ENOSPC");
                    int size = bytes.length;
                    bytes = Arrays.copyOf(bytes, size + length);
                    System.arraycopy(from, start, bytes, size, length);
                }
            };
        }
    }

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.files.put("/film", file);
    }

    @After
    public void stop() {
        server.close();
    }

    private void run(Task task) throws SourceException {
        new Transfer(
                        new WebContent(new Web(2000, 2000), server.root + "/film", Map.of()),
                        memory,
                        version,
                        (done, size, version) -> this.version = version,
                        pauses::add)
                .run(task);
    }

    private List<String> ranges() {
        return server.requests.stream().map(r -> r.headers().getFirst("Range")).toList();
    }

    @Test
    public void goesOnWhereTheConnectionBroke() throws Exception {
        server.cuts.addAll(List.of(200_000, 100_000));
        run(new Task());
        assertArrayEquals(file, memory.bytes);
        assertEquals(List.of("bytes=0-", "bytes=200000-", "bytes=300000-"), ranges());
        assertEquals(List.of(1000L, 1000L), pauses);
    }

    @Test
    public void goesOnAfterARestartOfTheApp() throws Exception {
        server.cuts.addAll(List.of(200_000, 0, 0, 0, 0));
        fails(Reason.UNREACHABLE, () -> run(new Task()));
        assertEquals(List.of(1000L, 2000L, 4000L, 8000L), pauses);
        assertEquals(200_000, memory.bytes.length);
        run(new Task());
        assertArrayEquals(file, memory.bytes);
    }

    @Test
    public void startsAgainIfTheFileHasChanged() throws Exception {
        server.cuts.add(200_000);
        fails(Reason.CANCELLED, () -> new Transfer(
                        new WebContent(new Web(2000, 2000), server.root + "/film", Map.of()),
                        memory,
                        "",
                        (done, size, version) -> this.version = version,
                        millis -> { throw new InterruptedException(); })
                .run(new Task()));
        byte[] other = sample(400_000);
        server.files.put("/film", other);
        server.version = "\"2\"";
        run(new Task());
        assertArrayEquals(other, memory.bytes);
    }

    @Test
    public void copiesFromServersWithoutRanges() throws Exception {
        server.ranges = false;
        server.cuts.add(200_000);
        run(new Task());
        assertArrayEquals(file, memory.bytes);
    }

    @Test
    public void completeFileNeedsNoSpace() throws Exception {
        run(new Task());
        memory.free = 0;
        memory.bytes = Arrays.copyOf(file, file.length);
        run(new Task());
        assertArrayEquals(file, memory.bytes);
    }

    @Test
    public void asksForSpaceFirst() {
        memory.free = Transfer.RESERVE + file.length - 1;
        fails(Reason.NO_SPACE, () -> run(new Task()));
        assertEquals(0, memory.bytes.length);
        memory.free = Transfer.RESERVE + file.length;
        memory.broken = true;
        fails(Reason.STORAGE, () -> run(new Task()));
        assertEquals(List.of(), pauses);
    }

    @Test
    public void refusesProtectedContentAndPlaylists() {
        for (String start :
                List.of(
                        "#EXTM3U\n#EXT-X-KEY:METHOD=SAMPLE-AES",
                        "<?xml version=\"1.0\"?><MPD>",
                        "<!DOCTYPE html><html>",
                        "\0\0\0\40ftypisom\0\0\0\0moov\0\0pssh\0")) {
            server.files.put("/film", start.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1));
            fails(Reason.PROTECTED, () -> run(new Task()));
            assertEquals(0, memory.bytes.length);
        }
        server.files.put("/film", file);
        server.type = "application/x-dtcp1; CONTENTFORMAT=video/mpeg";
        fails(Reason.PROTECTED, () -> run(new Task()));
    }

    @Test
    public void stopsAtOnceIfThereIsNoFileOrNoWish() {
        server.files.clear();
        fails(Reason.NOT_FOUND, () -> run(new Task()));
        Task cancelled = new Task();
        cancelled.cancel();
        fails(Reason.CANCELLED, () -> run(cancelled));
        assertEquals(List.of(), pauses);
    }
}
