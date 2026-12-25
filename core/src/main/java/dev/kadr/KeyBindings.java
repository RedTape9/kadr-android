package dev.kadr;

import java.util.*;
import java.util.stream.Collectors;

/** Which key does what: the defaults and what the user has changed about them. */
public final class KeyBindings {
    /** Pairs such as {@code 172=GUIDE}; a dash instead of a name means that the key does nothing. */
    static final Setting<String> CUSTOM = Setting.text("keys", "", 8000);

    private static final String NOTHING = "-";
    private final Settings settings;
    private final Map<Integer, Command> defaults;
    private String known = "";
    private Map<Integer, Command> custom = new LinkedHashMap<>();

    public KeyBindings(Settings settings, Map<Integer, Command> defaults) {
        this.settings = settings;
        this.defaults = defaults;
    }

    /** Null if the key has nothing to do. */
    public Command command(int key) {
        read();
        return custom.containsKey(key) ? custom.get(key) : defaults.get(key);
    }

    public List<Integer> keys(Command command) {
        read();
        Set<Integer> all = new LinkedHashSet<>(defaults.keySet());
        all.addAll(custom.keySet());
        return all.stream().filter(key -> command(key) == command).collect(Collectors.toList());
    }

    /** Takes the key away from the command it had. */
    public void bind(int key, Command command) {
        read();
        put(key, command);
        write();
    }

    /** Leaves the command without any key. */
    public void clear(Command command) {
        for (int key : keys(command)) put(key, null);
        write();
    }

    /** Back to the keys the command had in the beginning. */
    public void reset(Command command) {
        read();
        custom.entrySet()
                .removeIf(
                        entry ->
                                entry.getValue() == command
                                        || defaults.get(entry.getKey()) == command);
        write();
    }

    public void reset() {
        settings.reset(CUSTOM);
    }

    private void put(int key, Command command) {
        if (defaults.get(key) == command) custom.remove(key);
        else custom.put(key, command);
    }

    private void read() {
        String text = settings.get(CUSTOM);
        if (text.equals(known)) return;
        known = text;
        custom = new LinkedHashMap<>();
        for (String pair : text.split(" ")) {
            String[] parts = pair.split("=", 2);
            if (parts.length < 2 || !parts[0].matches("\\d{1,5}")) continue;
            int key = Integer.parseInt(parts[0]);
            if (parts[1].equals(NOTHING)) custom.put(key, null);
            for (Command command : Command.values())
                if (command.name().equals(parts[1])) custom.put(key, command);
        }
    }

    private void write() {
        settings.set(
                CUSTOM,
                custom.entrySet().stream()
                        .map(
                                entry ->
                                        entry.getKey()
                                                + "="
                                                + (entry.getValue() == null
                                                        ? NOTHING
                                                        : entry.getValue().name()))
                        .collect(Collectors.joining(" ")));
        known = settings.get(CUSTOM);
    }
}
