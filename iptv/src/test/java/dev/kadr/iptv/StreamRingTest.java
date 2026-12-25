package dev.kadr.iptv;

import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public class StreamRingTest {
    private static final int PACKET = 188;
    @Rule public final TemporaryFolder folder = new TemporaryFolder();
    private StreamRing ring;

    @After
    public void close() {
        if (ring != null) ring.close();
    }

    private StreamRing ring(long longest, long most) throws IOException {
        return ring = new StreamRing(new File(folder.getRoot(), "ring"), longest, most);
    }

    private static byte[] second(int time, int packets) {
        return StreamServer.second(time, packets);
    }

    private void fill(int from, int to, int packets) throws IOException {
        for (int i = from; i < to; i++) {
            byte[] data = second(i, packets);
            // As it comes from the network, in pieces of any size.
            for (int at = 0; at < data.length; at += 1000)
                ring.write(data, at, Math.min(1000, data.length - at));
        }
    }

    private static int content(byte[] packet) {
        return packet[20] & 0xff;
    }

    private byte[] packet(long time) throws IOException {
        try (InputStream in = ring.read(ring.at(time))) {
            byte[] result = new byte[PACKET];
            new DataInputStream(in).readFully(result);
            assertEquals("Starts with a packet", 0x47, result[0]);
            return result;
        }
    }

    @Test
    public void anyMomentCanBeFound() throws Exception {
        ring(3_600_000, 1 << 30);
        ring.begin("ts");
        fill(100, 160, 20);
        assertEquals("Counted from the start", 59_000, ring.end());
        assertEquals(0, ring.start());
        for (int second : new int[] {0, 7, 30, 58})
            assertEquals(100 + second, content(packet(second * 1000)), 1);
        assertEquals("Before the start", 100, content(packet(-5)));
        assertEquals("After the end", 159, content(packet(1_000_000)), 1);
    }

    @Test
    public void oldAndLargePartsAreDeleted() throws Exception {
        ring(20_000, 1 << 30);
        ring.begin("ts");
        // About one megabyte per second.
        fill(0, 60, 5600);
        assertTrue("" + ring.start(), ring.start() >= 30_000 && ring.start() <= 40_000);
        assertEquals(59_000, ring.end());
        ring.close();
        ring(3_600_000, 10 << 20);
        ring.begin("ts");
        fill(0, 60, 5600);
        long size = 0;
        for (File file : new File(folder.getRoot(), "ring").listFiles()) size += file.length();
        assertTrue("" + size, size <= 15 << 20 && size >= 6 << 20);
        ring.close();
        assertFalse(new File(folder.getRoot(), "ring").exists());
    }

    @Test
    public void readerThatIsTooLateContinuesWithTheOldest() throws Exception {
        ring(3_600_000, 9 << 20);
        ring.begin("ts");
        fill(0, 2, 5600);
        InputStream late = ring.read(ring.at(0));
        fill(2, 40, 5600);
        byte[] packet = new byte[PACKET];
        new DataInputStream(late).readFully(packet);
        assertEquals(0x47, packet[0]);
        assertTrue(content(packet) > 20);
    }

    @Test
    public void readerWaitsForWhatComesNext() throws Exception {
        ring(3_600_000, 1 << 30);
        ring.begin("ts");
        InputStream in = ring.read(ring.at(0));
        ExecutorService other = Executors.newSingleThreadExecutor();
        Future<Integer> read =
                other.submit(
                        () -> {
                            byte[] buffer = new byte[3 * PACKET];
                            new DataInputStream(in).readFully(buffer);
                            int end = in.read();
                            return buffer[PACKET] + end;
                        });
        Thread.sleep(100);
        assertFalse(read.isDone());
        ring.write(second(1, 3), 0, 3 * PACKET);
        Thread.sleep(100);
        assertFalse("There may be more", read.isDone());
        ring.finish();
        assertEquals(0x47 - 1, (int) read.get(5, TimeUnit.SECONDS));
        other.shutdownNow();
    }

    @Test
    public void newConnectionStartsWithAWholePacket() throws Exception {
        ring(3_600_000, 1 << 30);
        ring.begin("ts");
        ring.write(second(1, 3), 0, 2 * PACKET + 50);
        ring.begin("ts");
        // Its clock starts anywhere, which is no time that has passed.
        ring.write(second(500, 3), 0, 3 * PACKET);
        ring.write(second(501, 3), 0, 3 * PACKET);
        assertEquals(1000, ring.end());
        assertEquals(0x47, packet(1000)[0]);
        IptvException other = assertThrows(IptvException.class, () -> ring.begin("mp4"));
        assertEquals(Reason.WRONG_FORMAT, other.reason());
    }

    private static StreamCopy.Access access(StreamServer server) {
        return new StreamCopy.Access(new Http(1000, 1000), new Stream(server.root + "/a"), 0);
    }

    @Test
    public void feedReconnectsOnceItHasWorked() throws Exception {
        ring(3_600_000, 1 << 30);
        Task task = new Task();
        try (StreamServer server = new StreamServer()) {
            AtomicInteger visits = new AtomicInteger();
            server.pages.put(
                    "/a",
                    (request, to) -> {
                        to.write(second(visits.incrementAndGet(), 5));
                        to.flush();
                        if (visits.get() == 3) task.cancel();
                        throw new IOException();
                    });
            assertEquals(
                    Reason.CANCELLED,
                    new LiveFeed((attempt, current) -> access(server), ring, 0).run(task));
            assertEquals(3, visits.get());
        }
    }

    @Test
    public void feedThatNeverWorkedGivesUpAtOnce() throws Exception {
        ring(3_600_000, 1 << 30);
        try (StreamServer server = new StreamServer()) {
            LiveFeed feed = new LiveFeed((attempt, task) -> access(server), ring, 0);
            assertEquals(Reason.SERVER_ERROR, feed.run(new Task()));
            assertEquals("Readers are not kept waiting", -1, ring.read(ring.at(0)).read());
            assertTrue(ring.empty());
        }
    }
}
