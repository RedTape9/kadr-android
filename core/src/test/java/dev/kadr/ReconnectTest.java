package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

public class ReconnectTest {
    @Test
    public void limitCanChangeDuringAReconnection() {
        Reconnect reconnect = new Reconnect(2, 1000);
        assertTrue(reconnect.lost(0));
        reconnect.limit(3);
        assertTrue(reconnect.waiting());
        assertTrue(reconnect.due(1000));
        assertTrue(reconnect.lost(2000));
        reconnect.limit(1);
        assertEquals(2, reconnect.attempts());
        assertTrue(reconnect.due(9000));
        assertFalse(reconnect.lost(9000));
    }

    private final Reconnect reconnect = new Reconnect(5, 1000);

    private void assertWaits(long delay, long now) {
        assertTrue(reconnect.lost(now));
        assertEquals(delay, reconnect.remaining(now));
        assertFalse(reconnect.due(now + delay - 1));
        assertTrue(reconnect.due(now + delay));
        assertFalse("only once", reconnect.due(now + delay));
    }

    @Test
    public void waitsTwiceAsLongEachTimeAndThenGivesUp() {
        long now = 100;
        for (long delay : new long[] {1000, 2000, 4000, 8000, 16000}) {
            assertWaits(delay, now);
            now += delay + 50;
        }
        assertEquals(5, reconnect.attempt());
        assertFalse(reconnect.lost(now));
        assertFalse(reconnect.waiting());
    }

    @Test
    public void delayIsLimited() {
        Reconnect patient = new Reconnect(100, 1000);
        for (int i = 0; i < 99; i++) patient.lost(0);
        assertEquals(Reconnect.MAX_DELAY, patient.remaining(0));
    }

    @Test
    public void shortSuccessDoesNotStartOver() {
        assertWaits(1000, 0);
        reconnect.connected(1500);
        assertWaits(2000, 1500 + Reconnect.STABLE - 1);
    }

    @Test
    public void stableConnectionStartsOver() {
        assertWaits(1000, 0);
        assertWaits(2000, 2000);
        reconnect.connected(5000);
        assertWaits(1000, 5000 + Reconnect.STABLE);
    }

    @Test
    public void repeatedPlayingEventsDoNotMoveTheStart() {
        assertWaits(1000, 0);
        reconnect.connected(1000);
        reconnect.connected(1000 + Reconnect.STABLE - 1);
        assertWaits(1000, 1000 + Reconnect.STABLE);
    }

    @Test
    public void newNetworkConnectsAtOnceAndStartsOver() {
        assertWaits(1000, 0);
        assertWaits(2000, 2000);
        reconnect.now(5000);
        assertTrue(reconnect.due(5000));
        assertWaits(2000, 6000);
    }

    @Test
    public void canBeSwitchedOff() {
        assertFalse(new Reconnect(0, 1000).lost(0));
    }
}
