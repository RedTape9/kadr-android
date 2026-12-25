package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class PinTest {
    private final Map<String, String> saved = new HashMap<>();
    private long now = 1_000_000;

    private Pin open() {
        return new Pin(
                new Pin.Store() {
                    public String read(String key) {
                        return saved.get(key);
                    }

                    public void write(String key, String value) {
                        if (value == null) saved.remove(key);
                        else saved.put(key, value);
                    }
                },
                () -> now);
    }

    @Test
    public void onlyTheRightPinIsAccepted() {
        Pin pin = open();
        assertFalse(pin.exists());
        assertFalse("nothing to compare with", pin.check("1234"));
        pin.set("4711");
        assertTrue(open().exists());
        assertTrue(open().check("4711"));
        assertFalse(open().check("4712"));
        assertFalse(open().check(""));
        pin.clear();
        assertFalse(open().exists());
    }

    @Test
    public void neitherPinNorEqualityCanBeReadFromTheStore() {
        open().set("4711");
        String first = saved.toString();
        assertFalse(first.contains("4711"));
        open().set("4711");
        assertNotEquals("salted anew", first, saved.toString());
    }

    @Test
    public void pinsAreFourToTwelveDigits() {
        for (String bad : List.of("", "123", "12a4", "1234567890123", " 1234"))
            assertFalse(bad, Pin.valid(bad));
        assertTrue(Pin.valid("0000"));
        assertThrows(IllegalArgumentException.class, () -> open().set("1"));
    }

    private void fail(int times) {
        for (int i = 0; i < times; i++) assertFalse(open().check("0000"));
    }

    @Test
    public void wrongPinsLeadToGrowingPauses() {
        open().set("4711");
        fail(Pin.FREE - 1);
        assertEquals(0, open().waiting());
        fail(1);
        assertEquals(30_000, open().waiting());
        assertFalse("not even the right one", open().check("4711"));
        now += 30_000;
        assertEquals(0, open().waiting());
        fail(1);
        assertEquals(60_000, open().waiting());
        now += 60_000;
        assertTrue(open().check("4711"));
        fail(1);
        assertEquals("a right one forgives", 0, open().waiting());
    }

    @Test
    public void pausesHaveALimit() {
        open().set("4711");
        for (int i = 0; i < 40; i++) {
            fail(1);
            now += open().waiting();
        }
        fail(1);
        assertEquals(3_600_000, open().waiting());
    }

    @Test
    public void turningBackTheClockDoesNotHelp() {
        open().set("4711");
        fail(Pin.FREE);
        now -= 900_000;
        assertEquals(30_000, open().waiting());
        now += 10_000;
        assertEquals(20_000, open().waiting());
    }

    @Test
    public void damagedStoreLetsNobodyIn() {
        saved.put("pin", "rubbish");
        assertTrue(open().exists());
        assertFalse(open().check("4711"));
    }
}
