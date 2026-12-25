package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.*;
import java.nio.charset.*;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads XML piece by piece in constant memory. It skips document types and only knows the
 * predefined entities, so a file can neither include other files nor blow itself up. It forgives
 * what guides often get wrong, such as single ampersands and control characters.
 */
public final class XmlReader {
    public enum Event {
        START,
        END,
        TEXT,
        EOF
    }

    /** Longer texts are cut. */
    static final int LONGEST = 1 << 16;

    private final Reader in;
    private final char[] buffer = new char[1 << 14];
    private int position;
    private int end;
    private final StringBuilder text = new StringBuilder();
    private final Map<String, String> attributes = new HashMap<>();
    private String name = "";
    private boolean closing;

    public XmlReader(InputStream in) throws IOException {
        this.in = reader(in);
    }

    private static Reader reader(InputStream bytes) throws IOException {
        BufferedInputStream in = new BufferedInputStream(bytes, 1 << 16);
        in.mark(400);
        byte[] start = new byte[200];
        int length = 0;
        for (int b; length < start.length && (b = in.read()) >= 0; ) start[length++] = (byte) b;
        in.reset();
        return new InputStreamReader(in, charset(new String(start, 0, length, StandardCharsets.ISO_8859_1)));
    }

    private static Charset charset(String start) {
        if (start.startsWith("\u00fe\u00ff") || start.startsWith("\u00ff\u00fe"))
            return StandardCharsets.UTF_16;
        var declared =
                java.util.regex.Pattern.compile("<\\?xml[^>]*encoding\\s*=\\s*[\"']([\\w.:-]+)[\"'].*",
                                java.util.regex.Pattern.DOTALL)
                        .matcher(start);
        try {
            // A readable declaration rules out encodings with more than one byte per letter.
            if (declared.find() && !declared.group(1).toUpperCase(java.util.Locale.ROOT).startsWith("UTF-"))
                return Charset.forName(declared.group(1));
        } catch (IllegalArgumentException unknown) {
            // UTF-8 is the best guess then.
        }
        return StandardCharsets.UTF_8;
    }

    /** Name of the element that has just started or ended. */
    public String name() {
        return name;
    }

    /** Attribute of the element that has just started, or empty. */
    public String attribute(String name) {
        return attributes.getOrDefault(name, "");
    }

    public String text() {
        return text.toString();
    }

    public Event next() throws IOException {
        if (closing) {
            closing = false;
            return Event.END;
        }
        while (true) {
            int c = read();
            if (c < 0) return Event.EOF;
            if (c != '<') {
                position--;
                text('<');
                return Event.TEXT;
            }
            c = read();
            if (c == '?') skip("?>");
            else if (c == '!') {
                if (declaration()) return Event.TEXT;
            } else if (c == '/') {
                name = name(read());
                skip(">");
                return Event.END;
            } else if (Character.isLetter(c) || c == '_') {
                start(c);
                return Event.START;
            } else if (c < 0) return Event.EOF;
            else {
                // A bracket that should have been written as an entity.
                position--;
                text.setLength(0);
                text.append('<');
                return Event.TEXT;
            }
        }
    }

    /**
     * @return whether it was a text section
     */
    private boolean declaration() throws IOException {
        int c = read();
        if (c == '-') {
            read();
            skip("-->");
        } else if (c == '[') {
            skip("[");
            text.setLength(0);
            until("]]>", text);
            return true;
        } else {
            int depth = 1;
            boolean subset = false;
            // The internal subset of a document type contains declarations of its own.
            for (; c >= 0 && (depth > 0 || subset); c = read()) {
                if (c == '[') subset = true;
                else if (c == ']') subset = false;
                else if (c == '<') depth++;
                else if (c == '>') depth--;
                else if (c == '"' || c == '\'') skip(String.valueOf((char) c));
                if (depth == 0 && !subset) return false;
            }
        }
        return false;
    }

    private void start(int first) throws IOException {
        name = name(first);
        attributes.clear();
        int c = read();
        while (c >= 0 && c != '>') {
            if (c == '/') {
                closing = true;
                c = read();
                continue;
            }
            if (c <= ' ' || c == '=' || c == '"' || c == '\'') {
                c = read();
                continue;
            }
            closing = false;
            String attribute = name(c);
            c = read();
            while (c >= 0 && c <= ' ') c = read();
            if (c != '=') continue;
            do c = read();
            while (c >= 0 && c <= ' ');
            if (c != '"' && c != '\'') continue;
            text((char) c);
            read();
            if (attributes.size() < 50) attributes.put(attribute, text.toString());
            c = read();
        }
        if (c < 0) throw new IptvException(Reason.DAMAGED);
    }

    private String name(int first) throws IOException {
        StringBuilder result = new StringBuilder();
        int c = first;
        while (c > ' ' && c != '>' && c != '/' && c != '=' && c != '<') {
            if (result.length() < 100) result.append((char) c);
            c = read();
        }
        if (c >= 0) position--;
        return result.toString();
    }

    /** Collects text in front of the given character, which is left to be read. */
    private void text(char stop) throws IOException {
        text.setLength(0);
        for (int c = read(); c >= 0; c = read()) {
            if (c == stop) {
                position--;
                return;
            }
            if (c == '&') entity();
            else add(c);
        }
    }

    private void add(int c) {
        if (text.length() < LONGEST && (c >= ' ' || c == '\n' || c == '\t')) text.append((char) c);
    }

    private void entity() throws IOException {
        StringBuilder entity = new StringBuilder();
        int c = read();
        while (entity.length() < 10 && (c == '#' || c < 128 && Character.isLetterOrDigit(c))) {
            entity.append((char) c);
            c = read();
        }
        String value = c == ';' ? entity(entity.toString()) : null;
        if (value == null) {
            if (c >= 0) position--;
            value = "&" + entity;
        }
        if (text.length() < LONGEST) text.append(value);
    }

    private static String entity(String name) {
        switch (name) {
            case "amp":
                return "&";
            case "lt":
                return "<";
            case "gt":
                return ">";
            case "quot":
                return "\"";
            case "apos":
                return "'";
            case "nbsp":
                return " ";
            default:
                break;
        }
        if (!name.startsWith("#")) return null;
        try {
            boolean hex = name.startsWith("#x") || name.startsWith("#X");
            int code = hex ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
            if (!Character.isValidCodePoint(code)) return null;
            return code < ' ' ? " " : new String(Character.toChars(code));
        } catch (NumberFormatException damaged) {
            return null;
        }
    }

    private void skip(String stop) throws IOException {
        until(stop, null);
    }

    private void until(String stop, StringBuilder to) throws IOException {
        int length = stop.length();
        char[] last = new char[length];
        long count = 0;
        for (int c = read(); c >= 0; c = read()) {
            if (to != null && count >= length) add(last[0]);
            System.arraycopy(last, 1, last, 0, length - 1);
            last[length - 1] = (char) c;
            if (++count >= length && stop.contentEquals(java.nio.CharBuffer.wrap(last))) return;
        }
        throw new IptvException(Reason.DAMAGED);
    }

    /**
     * After this, {@code position--} returns the character once, even at the start of a new
     * buffer.
     */
    private int read() throws IOException {
        if (position >= end) {
            int count;
            do count = in.read(buffer, 0, buffer.length);
            while (count == 0);
            if (count < 0) return -1;
            position = 0;
            end = count;
        }
        return buffer[position++];
    }
}
