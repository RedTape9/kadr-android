package dev.kadr.iptv;

import static org.junit.Assert.*;

import dev.kadr.iptv.IptvException.Reason;

import org.junit.*;

import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class RecordingRunTest {
    private final List<ByteArrayOutputStream> parts = new ArrayList<>();
    private final Task task = new Task();
    private final Http http = new Http(2000, 2000);
    private long free = Long.MAX_VALUE;
    private volatile long until = Long.MAX_VALUE;
    private StreamServer server;

    private final RecordingRun.Shelf shelf =
            new RecordingRun.Shelf() {
                public OutputStream create(String extension) {
                    parts.add(new ByteArrayOutputStream());
                    return parts.get(parts.size() - 1);
                }

                public void discard() {
                    parts.remove(parts.size() - 1);
                }

                public long free() {
                    return free;
                }
            };

    @Before
    public void start() throws Exception {
        server = new StreamServer();
    }

    @After
    public void stop() {
        server.close();
    }

    private Reason run(String path) {
        return new RecordingRun(
                        (attempt, task) ->
                                new StreamCopy.Access(http, new Stream(server.root + path), 0),
                        shelf,
                        (running, bytes) -> {},
                        System::currentTimeMillis,
                        () -> until)
                .run(task);
    }

    @Test
    public void stopsWhenTheTimeIsOver() {
        server.endless("/a");
        until = System.currentTimeMillis() + 400;
        assertNull(run("/a"));
        assertEquals(1, parts.size());
        assertTrue(parts.get(0).size() > 0);
        assertEquals("Whole packets", 0, parts.get(0).size() % 188);
    }

    @Test
    public void goesOnInAnotherPartAfterTheConnectionWasLost() {
        AtomicInteger visits = new AtomicInteger();
        server.pages.put(
                "/a",
                (request, to) -> {
                    int visit = visits.incrementAndGet();
                    to.write(StreamServer.packets(20, visit));
                    to.flush();
                    if (visit == 3) until = 0;
                    throw new IOException();
                });
        assertNull(run("/a"));
        assertEquals(3, parts.size());
        assertEquals(20 * 188, parts.get(1).size());
        assertEquals(2, parts.get(1).toByteArray()[10]);
    }

    @Test
    public void serverMayComeBackLater() {
        until = System.currentTimeMillis() + 3000;
        server.pages.put("/a", (request, to) -> {});
        new Timer(true)
                .schedule(
                        new TimerTask() {
                            public void run() {
                                server.endless("/a");
                            }
                        },
                        500);
        assertNull(run("/a"));
        assertEquals(1, parts.size());
    }

    @Test
    public void tellsWhyNothingWasRecorded() {
        until = System.currentTimeMillis() + 300;
        assertEquals(Reason.SERVER_ERROR, run("/missing"));
        assertTrue(parts.isEmpty());
    }

    @Test
    public void protectedBroadcastLeavesNothingBehind() {
        byte[] scrambled = StreamServer.packets(5000, 9);
        for (int i = 0; i < scrambled.length; i += 188) scrambled[i + 3] = (byte) 0xd0;
        server.bytes("/a", scrambled);
        assertEquals(Reason.PROTECTED, run("/a"));
        assertTrue(parts.isEmpty());
        assertEquals("Not tried again", 1, server.asked.size());
    }

    @Test
    public void someSpaceIsLeftForTheDevice() {
        server.endless("/a");
        free = RecordingRun.RESERVE - 1;
        assertEquals(Reason.STORAGE, run("/a"));
        assertTrue(parts.isEmpty());
    }

    @Test
    public void canBeStoppedWhileWaiting() {
        new Timer(true)
                .schedule(
                        new TimerTask() {
                            public void run() {
                                task.cancel();
                            }
                        },
                        300);
        assertEquals(Reason.CANCELLED, run("/missing"));
    }
}
