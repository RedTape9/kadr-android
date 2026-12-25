package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class KeyBindingsTest {
    private final Settings settings = new Settings(new MemorySettings(new HashMap<>()));
    private final Map<Integer, Command> defaults = new LinkedHashMap<>();
    private final KeyBindings keys;

    public KeyBindingsTest() {
        defaults.put(62, Command.TOGGLE);
        defaults.put(85, Command.TOGGLE);
        defaults.put(165, Command.INFO);
        keys = new KeyBindings(settings, defaults);
    }

    @Test
    public void startsWithTheDefaults() {
        assertEquals(Command.TOGGLE, keys.command(62));
        assertNull(keys.command(63));
        assertEquals(List.of(62, 85), keys.keys(Command.TOGGLE));
        assertEquals(List.of(), keys.keys(Command.GUIDE));
    }

    @Test
    public void aKeyHasOneCommandAtMost() {
        keys.bind(62, Command.GUIDE);
        assertEquals(Command.GUIDE, keys.command(62));
        assertEquals(List.of(85), keys.keys(Command.TOGGLE));
        keys.bind(62, Command.INFO);
        assertEquals(List.of(), keys.keys(Command.GUIDE));
        assertEquals(List.of(62, 165), sorted(Command.INFO));
    }

    private List<Integer> sorted(Command command) {
        List<Integer> result = new ArrayList<>(keys.keys(command));
        Collections.sort(result);
        return result;
    }

    @Test
    public void choicesSurviveARestart() {
        keys.bind(183, Command.GUIDE);
        keys.clear(Command.INFO);
        KeyBindings again = new KeyBindings(settings, defaults);
        assertEquals(Command.GUIDE, again.command(183));
        assertNull(again.command(165));
        assertEquals(Command.TOGGLE, again.command(85));
    }

    @Test
    public void resettingACommandTakesItsKeysBack() {
        keys.bind(62, Command.GUIDE);
        keys.bind(183, Command.TOGGLE);
        keys.reset(Command.TOGGLE);
        assertEquals(List.of(62, 85), keys.keys(Command.TOGGLE));
        assertNull(keys.command(183));
        assertNull(keys.command(63));
    }

    @Test
    public void damagedTextIsSkipped() {
        settings.set(KeyBindings.CUSTOM, "x=GUIDE 62= 85=NOTHING 183=GUIDE =");
        assertEquals(Command.TOGGLE, keys.command(62));
        assertEquals(Command.TOGGLE, keys.command(85));
        assertEquals(Command.GUIDE, keys.command(183));
    }

    @Test
    public void followsAResetOfAllSettings() {
        keys.bind(62, Command.GUIDE);
        settings.reset();
        assertEquals(Command.TOGGLE, keys.command(62));
    }
}
