package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.List;

public class LiveLogicTest {
    @Test
    public void everyVariantIsTriedOnce() {
        Fallback variants = new Fallback(3);
        assertTrue(variants.next(0));
        assertTrue(variants.next(0));
        assertEquals(2, variants.current());
        assertFalse(variants.next(0));
        assertFalse(new Fallback(1).next(0));
    }

    @Test
    public void stableVariantAllowsAnotherRound() {
        Fallback variants = new Fallback(2);
        assertTrue(variants.next(0));
        variants.playing(1000);
        assertFalse("Ran for a moment only", variants.next(2000));
        variants.playing(3000);
        variants.playing(20_000);
        assertTrue(variants.next(3000 + Fallback.STABLE));
        assertEquals(0, variants.current());
        variants.choose(1);
        assertTrue(variants.next(0));
        assertEquals(0, variants.current());
    }

    @Test
    public void numberIsCompleteAfterAPause() {
        NumberEntry entry = new NumberEntry();
        assertEquals(-1, entry.finished(9999));
        entry.digit(1, 0);
        entry.digit(2, 1000);
        assertEquals("12", entry.text());
        assertEquals(-1, entry.finished(1000 + NumberEntry.PAUSE - 1));
        assertEquals(12, entry.finished(1000 + NumberEntry.PAUSE));
        assertEquals("", entry.text());
        for (int i = 0; i < 9; i++) entry.digit(9, 0);
        assertEquals(99_999, entry.confirm());
        assertEquals(-1, entry.confirm());
    }

    @Test
    public void knowsWhatCanBePlayed() {
        for (String address :
                List.of("http://h/1", "HTTPS://u:p@h/1", "udp://@239.0.0.1:1234", "rtmp://h/a/b"))
            assertTrue(address, Protocols.playable(address));
        for (String address : List.of("srt://h:1", "rtmps://h/a")) {
            assertTrue(address, Protocols.network(address));
            assertFalse(address, Protocols.playable(address));
        }
        for (String address : List.of("file:///x", "content://a/b", "x", "", "http:///x", "ftp://h/a"))
            assertFalse(address, Protocols.network(address));
    }

    @Test
    public void videosOnServersNeedAnotherAddressFirst() {
        for (String address : List.of("smb://nas/a", "sftp://nas/a", "nfs://nas/a"))
            assertTrue(address, Protocols.playable(address));
        assertTrue(Protocols.network("kadr://12/a"));
        assertFalse(Protocols.playable("kadr://12/a"));
        assertTrue(LibraryBackup.allowed("kadr://12/a"));
        assertFalse(Preview.possible("kadr://12/a", 1000, true));
    }

    @Test
    public void multicastCanBeRelayed() {
        String relay = "http://192.168.1.1:4022/";
        assertEquals(
                "http://192.168.1.1:4022/udp/239.1.2.3:1234",
                Protocols.relayed("udp://@239.1.2.3:1234", relay));
        assertEquals(
                "http://192.168.1.1:4022/rtp/232.0.0.1:5000",
                Protocols.relayed("rtp://10.0.0.1@232.0.0.1:5000?x=1", relay));
        assertEquals("udp://@239.1.2.3:1", Protocols.relayed("udp://@239.1.2.3:1", ""));
        assertEquals("udp://10.0.0.1:1", Protocols.relayed("udp://10.0.0.1:1", relay));
        assertTrue(Protocols.multicast("udp://@[ff02::1]:1234"));
        assertFalse(Protocols.multicast("http://239.1.2.3/"));
    }
}
