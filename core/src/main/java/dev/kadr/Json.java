package dev.kadr;

import java.util.*;

/**
 * JSON as maps, lists, texts, numbers (Long or Double), Booleans and null. Damaged text leads to an
 * {@link IllegalArgumentException} that does not quote it.
 */
public final class Json {
    private static final int DEEPEST = 32;
    private final String text;
    private int at;

    private Json(String text) {
        this.text = text;
    }

    public static Object read(String text) {
        Json json = new Json(text);
        Object result = json.value(0);
        json.space();
        if (json.at < text.length()) throw json.damaged();
        return result;
    }

    private IllegalArgumentException damaged() {
        return new IllegalArgumentException("Damaged JSON at " + at);
    }

    private void space() {
        while (at < text.length() && " \t\r\n".indexOf(text.charAt(at)) >= 0) at++;
    }

    private char peek() {
        space();
        if (at >= text.length()) throw damaged();
        return text.charAt(at);
    }

    private boolean take(char expected) {
        if (peek() != expected) return false;
        at++;
        return true;
    }

    private void need(char expected) {
        if (!take(expected)) throw damaged();
    }

    private Object value(int depth) {
        if (depth > DEEPEST) throw damaged();
        return switch (peek()) {
            case '{' -> object(depth);
            case '[' -> array(depth);
            case '"' -> string();
            case 't' -> word("true", Boolean.TRUE);
            case 'f' -> word("false", Boolean.FALSE);
            case 'n' -> word("null", null);
            default -> number();
        };
    }

    private Object word(String word, Object value) {
        if (!text.startsWith(word, at)) throw damaged();
        at += word.length();
        return value;
    }

    private Map<String, Object> object(int depth) {
        Map<String, Object> result = new LinkedHashMap<>();
        need('{');
        if (take('}')) return result;
        do {
            if (peek() != '"') throw damaged();
            String key = string();
            need(':');
            result.put(key, value(depth + 1));
        } while (take(','));
        need('}');
        return result;
    }

    private List<Object> array(int depth) {
        List<Object> result = new ArrayList<>();
        need('[');
        if (take(']')) return result;
        do result.add(value(depth + 1));
        while (take(','));
        need(']');
        return result;
    }

    private String string() {
        StringBuilder result = new StringBuilder();
        at++;
        while (at < text.length()) {
            char c = text.charAt(at++);
            if (c == '"') return result.toString();
            result.append(c == '\\' ? escaped() : c);
        }
        throw damaged();
    }

    private char escaped() {
        if (at >= text.length()) throw damaged();
        char c = text.charAt(at++);
        switch (c) {
            case 'n':
                return '\n';
            case 't':
                return '\t';
            case 'r':
                return '\r';
            case 'b':
                return '\b';
            case 'f':
                return '\f';
            case 'u':
                if (at + 4 > text.length()) throw damaged();
                at += 4;
                int code = 0;
                for (int i = at - 4; i < at; i++) {
                    int digit = Character.digit(text.charAt(i), 16);
                    if (digit < 0) throw damaged();
                    code = code * 16 + digit;
                }
                return (char) code;
            case '"':
            case '\\':
            case '/':
                return c;
            default:
                throw damaged();
        }
    }

    private Object number() {
        int start = at;
        while (at < text.length() && "+-.0123456789eE".indexOf(text.charAt(at)) >= 0) at++;
        String number = text.substring(start, at);
        try {
            if (number.matches("-?\\d{1,18}")) return Long.valueOf(number);
            return Double.valueOf(number);
        } catch (NumberFormatException wrong) {
            throw damaged();
        }
    }

    public static String write(Object value) {
        StringBuilder out = new StringBuilder();
        write(value, out);
        return out.toString();
    }

    private static void write(Object value, StringBuilder out) {
        if (value instanceof Map<?, ?> map) {
            String separator = "{";
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.append(separator);
                quote(entry.getKey().toString(), out);
                out.append(':');
                write(entry.getValue(), out);
                separator = ",";
            }
            out.append(map.isEmpty() ? "{}" : "}");
        } else if (value instanceof Collection<?> list) {
            String separator = "[";
            for (Object item : list) {
                out.append(separator);
                write(item, out);
                separator = ",";
            }
            out.append(list.isEmpty() ? "[]" : "]");
        } else if (value == null || value instanceof Number || value instanceof Boolean)
            out.append(value);
        else quote(value.toString(), out);
    }

    private static void quote(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c == '\n') out.append("\\n");
            else if (c < 32 || Character.isSurrogate(c))
                out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else out.append(c);
        }
        out.append('"');
    }

    // Reading what somebody else may have written: anything unexpected counts as missing.

    public static Map<?, ?> map(Object value) {
        return value instanceof Map<?, ?> map ? map : Collections.emptyMap();
    }

    public static List<?> list(Object value) {
        return value instanceof List<?> list ? list : Collections.emptyList();
    }

    public static String string(Object value) {
        return value instanceof String string ? string : "";
    }

    public static long number(Object value) {
        return value instanceof Number number ? number.longValue() : 0;
    }

    public static boolean flag(Object value) {
        return Boolean.TRUE.equals(value);
    }
}
