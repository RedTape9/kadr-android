package dev.kadr.iptv;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.*;

/**
 * Reads lines of UTF-8, or of one of the old Windows encodings where a line is not valid UTF-8.
 * Lists are often pasted together, so every line is judged on its own.
 */
final class TextLines {
    /** Long enough for embedded pictures. */
    static final int LONGEST = 1 << 20;

    private static final Charset CYRILLIC = Charset.forName("windows-1251");
    private static final Charset WESTERN = Charset.forName("windows-1252");
    private final CharsetDecoder utf8 = StandardCharsets.UTF_8.newDecoder();
    private final InputStream in;
    private final byte[] buffer = new byte[1 << 16];
    private byte[] line = new byte[1 << 10];
    private int position;
    private int end;
    private int length;
    private long count;
    private int dropped;
    private boolean first = true;

    TextLines(InputStream in) {
        this.in = in;
    }

    /** Bytes read so far. */
    long count() {
        return count;
    }

    /** Lines that were longer than {@link #LONGEST} and left out. */
    int dropped() {
        return dropped;
    }

    /** The next line that is not empty, without surrounding spaces, or null at the end. */
    String next() throws IOException {
        while (true) {
            if (!read()) return null;
            if (length < 0) {
                dropped++;
                continue;
            }
            String text = decode().trim();
            if (!text.isEmpty()) return text;
        }
    }

    private boolean read() throws IOException {
        length = 0;
        while (true) {
            if (position == end) {
                position = 0;
                end = Math.max(0, in.read(buffer, 0, buffer.length));
                if (end == 0) return length != 0;
                count += end;
            }
            int from = position;
            while (position < end && buffer[position] != '\n' && buffer[position] != '\r') position++;
            append(from, position - from);
            if (position == end) continue;
            position++;
            return true;
        }
    }

    private void append(int from, int size) {
        if (length < 0 || size == 0) return;
        if (length + size > LONGEST) {
            length = -1;
            return;
        }
        if (length + size > line.length)
            line = java.util.Arrays.copyOf(line, Math.max(line.length * 2, length + size));
        System.arraycopy(buffer, from, line, length, size);
        length += size;
    }

    private String decode() {
        int from = 0;
        if (first && length >= 3 && line[0] == (byte) 0xef && line[1] == (byte) 0xbb && line[2] == (byte) 0xbf)
            from = 3;
        first = false;
        try {
            return utf8.decode(ByteBuffer.wrap(line, from, length - from)).toString();
        } catch (CharacterCodingException other) {
            return new String(line, from, length - from, words() ? CYRILLIC : WESTERN);
        }
    }

    /** Cyrillic words consist of high bytes, while accented letters mostly stand alone. */
    private boolean words() {
        int adjacent = 0;
        int alone = 0;
        for (int i = 0; i < length; ) {
            int start = i;
            while (i < length && line[i] < 0) i++;
            if (i - start > 1) adjacent += i - start;
            else if (i > start) alone++;
            if (i == start) i++;
        }
        return adjacent > alone;
    }
}
