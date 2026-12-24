package dev.kadr;

import static dev.kadr.Failure.*;
import static org.junit.Assert.*;

import org.junit.Test;

public class FailureTest {
    @Test
    public void statusTellsWhyTheServerRefused() {
        assertEquals(DENIED, Failure.fromStatus(401));
        assertEquals(DENIED, Failure.fromStatus(403));
        assertEquals(NOT_FOUND, Failure.fromStatus(404));
        assertEquals(NOT_FOUND, Failure.fromStatus(410));
        assertEquals(FORMAT, Failure.fromStatus(200));
        assertEquals(NETWORK, Failure.fromStatus(503));
        assertEquals(NETWORK, Failure.fromStatus(302));
        assertEquals(NETWORK, Failure.fromStatus(-1));
    }
}
