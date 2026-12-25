package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Reads JSON of servers that do not agree on types: all values become text, so 1, "1" and 1.0 do
 * not have to be told apart. Objects become maps, arrays lists, and null is left out.
 */
public final class Json {
    private static final int DEEPEST = 32;
    private static final int MOST_VALUES = 200_000;
    private static final int LONGEST = 1 << 16;
    private final Reader in;
    private int next;
    private int values;

    private Json(InputStream in) throws IOException {
        this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16);
        advance();
        if (next == '\ufeff') advance();
    }

    interface Handler {
        void accept(Map<String, Object> entry) throws IOException;
    }

    /** Reads a document that fits into memory: a map, list or text, or null. */
    public static Object read(InputStream in) throws IOException {
        return new Json(in).value(0);
    }

    /**
     * Streams the objects of a list. Some servers send an object with numbered entries instead,
     * or anything else that is empty for an empty list.
     *
     * @return number of entries that are no objects
     */
    static int each(InputStream in, Handler handler) throws IOException {
        Json json = new Json(in);
        json.space();
        int open = json.next;
        if (open != '[' && open != '{') {
            if (open >= 0 && json.value(0) instanceof String text && !text.isEmpty() && !text.equals("false"))
                throw new IptvException(Reason.WRONG_FORMAT);
            return 0;
        }
        int close = open == '[' ? ']' : '}';
        int skipped = 0;
        json.advance();
        while (json.more(close)) {
            if (open == '{') json.key();
            json.values = 0;
            Object value = json.value(1);
            if (value instanceof Map<?, ?> map) handler.accept(cast(map));
            else skipped++;
        }
        return skipped;
    }

    interface Fields {
        /**
         * @param name of the field, or empty within a list
         * @param value a map, list or text
         */
        void accept(String name, Object value) throws IOException;
    }

    /**
     * Streams what is nested in objects, for example the list "data" within "js".
     *
     * @param path names of the objects that lead to the wanted list or object
     * @param beside receives the fields next to the path
     * @return whether the path exists
     */
    static boolean nested(InputStream in, List<String> path, Fields entries, Fields beside)
            throws IOException {
        return new Json(in).descend(path, entries, beside);
    }

    private boolean descend(List<String> path, Fields entries, Fields beside) throws IOException {
        space();
        int open = next;
        if (open != '{' && (open != '[' || !path.isEmpty())) {
            Object other = value(1);
            if (other != null) beside.accept("", other);
            return false;
        }
        boolean found = path.isEmpty();
        advance();
        while (more(open == '{' ? '}' : ']')) {
            String name = open == '{' ? key() : "";
            values = 0;
            if (!path.isEmpty() && name.equals(path.get(0))) {
                found |= descend(path.subList(1, path.size()), entries, beside);
                continue;
            }
            Object value = value(1);
            if (value != null) (path.isEmpty() ? entries : beside).accept(name, value);
        }
        return found;
    }

    /** The object itself, or an empty one if it is something else. */
    static Map<String, Object> object(Object value) {
        return value instanceof Map<?, ?> map ? cast(map) : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    /** The object of that name, or an empty one. */
    public static Map<String, Object> object(Object parent, String name) {
        return parent instanceof Map<?, ?> map && map.get(name) instanceof Map<?, ?> child
                ? cast(child)
                : Map.of();
    }

    /** Entries of a list, or values of an object. */
    public static Collection<?> entries(Object value) {
        if (value instanceof List<?> list) return list;
        return value instanceof Map<?, ?> map ? map.values() : List.of();
    }

    /** The first of these values that is a text and not empty, or an empty one. */
    public static String text(Map<String, Object> object, String... names) {
        for (String name : names)
            if (object.get(name) instanceof String text && !text.trim().isEmpty()) return text.trim();
        return "";
    }

    /** Also accepts fractions; 0 if it is no number. */
    public static long number(Map<String, Object> object, String... names) {
        String text = text(object, names);
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException other) {
            try {
                return (long) Double.parseDouble(text);
            } catch (NumberFormatException none) {
                return 0;
            }
        }
    }

    private void advance() throws IOException {
        next = in.read();
    }

    private void space() throws IOException {
        while (next >= 0 && next <= ' ') advance();
    }

    private static IptvException damaged() {
        return new IptvException(Reason.DAMAGED);
    }

    private Object value(int depth) throws IOException {
        if (depth > DEEPEST || ++values > MOST_VALUES) throw damaged();
        space();
        switch (next) {
            case -1:
                throw damaged();
            case '"':
                return string();
            case '{':
                {
                    Map<String, Object> result = new HashMap<>();
                    advance();
                    while (more('}')) {
                        String key = key();
                        Object value = value(depth + 1);
                        if (value != null) result.put(key, value);
                    }
                    return result;
                }
            case '[':
                {
                    List<Object> result = new ArrayList<>();
                    advance();
                    while (more(']')) {
                        Object value = value(depth + 1);
                        if (value != null) result.add(value);
                    }
                    return result;
                }
            default:
                return word();
        }
    }

    /** Moves to the next entry, or behind the end. */
    private boolean more(int close) throws IOException {
        space();
        while (next == ',') {
            advance();
            space();
        }
        if (next < 0) throw damaged();
        if (next != close) return true;
        advance();
        return false;
    }

    private String key() throws IOException {
        space();
        if (next != '"') throw damaged();
        String result = string();
        space();
        if (next != ':') throw damaged();
        advance();
        return result;
    }

    private String word() throws IOException {
        StringBuilder result = new StringBuilder();
        while (next > ' ' && ",]}:\"[{<".indexOf(next) < 0) {
            if (result.length() > 100) throw new IptvException(Reason.WRONG_FORMAT);
            result.append((char) next);
            advance();
        }
        String word = result.toString();
        if (word.equals("null")) return null;
        if (!word.matches("true|false|-?[0-9.]+([eE][+-]?[0-9]+)?"))
            throw new IptvException(Reason.WRONG_FORMAT);
        return word;
    }

    private String string() throws IOException {
        StringBuilder result = new StringBuilder();
        for (advance(); next != '"'; advance()) {
            if (next < 0) throw damaged();
            int c = next;
            if (c == '\\') {
                advance();
                c =
                        switch (next) {
                            case 'n' -> '\n';
                            case 't' -> '\t';
                            case 'r', 'b', 'f' -> ' ';
                            case 'u' -> unicode();
                            case -1 -> throw damaged();
                            default -> next;
                        };
            }
            if (result.length() < LONGEST) result.append((char) c);
        }
        advance();
        return result.toString();
    }

    private int unicode() throws IOException {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            advance();
            int digit = Character.digit(next, 16);
            if (digit < 0) throw damaged();
            result = result * 16 + digit;
        }
        return result;
    }
}
