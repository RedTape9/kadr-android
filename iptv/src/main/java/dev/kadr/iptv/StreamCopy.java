package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.*;
import java.security.GeneralSecurityException;
import java.util.*;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Copies a broadcast exactly as the server sends it: a stream over HTTP, or the segments of an HLS
 * playlist one after the other. After a failure {@link #run} can be called again and goes on
 * where the playlist allows it. Not for several threads.
 */
public final class StreamCopy {
    /** Receives the content. What it throws ends the copy with {@link Reason#STORAGE}. */
    public interface Target {
        /** What follows belongs to a new file. */
        void begin(String extension) throws IOException;

        void write(byte[] data, int from, int count) throws IOException;
    }

    private static final long LONGEST_LIST = 8 << 20;
    private static final long LONGEST_SEGMENT = 1L << 30;
    private static final int LONGEST_HEADER = 4 << 20;
    private static final int BUFFER = 1 << 16;

    /** Segments that are played before the running one, so that nothing is waited for. */
    private static final int BEHIND = 3;

    private static final int PIECE = 100;
    private final Map<String, byte[]> keys = new HashMap<>();
    private Http http;
    private Map<String, String> headers;
    private String origin;
    private String followed;
    private long next, failed = -1;

    /**
     * How to reach a stream.
     *
     * @param limit most lines of the picture, or 0
     */
    public record Access(Http http, Stream stream, int limit) {
        @Override
        public String toString() {
            return "Access";
        }
    }

    /**
     * Copies until the stream ends.
     *
     * @return whether it is known to be complete; otherwise the server just stopped sending
     */
    public boolean run(Access access, Target target, Task task) throws IptvException {
        http = access.http();
        Stream stream = access.stream();
        headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        headers.putAll(stream.headers());
        // Pictures cannot be made smaller, and packed content would have to be unpacked.
        headers.put("Accept-Encoding", "identity");
        origin = stream.address();
        String address = stream.address();
        // A list of variants leads to a list of segments.
        for (int i = 0; i < 3; i++) {
            Http.Answer answer = ask(address, Long.MAX_VALUE, task);
            try (PushbackInputStream in = new PushbackInputStream(answer.body(), PIECE)) {
                byte[] start = start(in);
                if (!playlist(start)) {
                    if (i > 0) throw new IptvException(Reason.WRONG_FORMAT);
                    direct(in, start, target, task);
                    return false;
                }
                HlsList list = read(in, answer.address());
                if (list.variants().isEmpty()) {
                    in.close();
                    follow(address, list, target, task);
                    return true;
                }
                address = list.choose(access.limit()).address();
            } catch (IOException failure) {
                throw known(failure);
            }
        }
        throw new IptvException(Reason.WRONG_FORMAT);
    }

    private static IptvException known(IOException failure) {
        return failure instanceof IptvException known
                ? known
                : new IptvException(Reason.UNREACHABLE);
    }

    private Http.Answer ask(String address, long most, Task task) throws IptvException {
        return http.ask(address, headers(address), most, task);
    }

    /** Logins are only meant for the server the list came from. */
    private Map<String, String> headers(String address) throws IptvException {
        if (Http.sameOrigin(Http.parse(null, origin), Http.parse(null, address))) return headers;
        Map<String, String> result = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        result.putAll(headers);
        result.remove("Authorization");
        result.remove("Cookie");
        return result;
    }

    private static byte[] start(PushbackInputStream in) throws IOException {
        byte[] start = new byte[PIECE];
        int count = 0;
        for (int read; count < PIECE; count += read) {
            read = in.read(start, count, PIECE - count);
            if (read < 0) break;
        }
        in.unread(start, 0, count);
        return Arrays.copyOf(start, count);
    }

    private static boolean playlist(byte[] start) {
        return new String(start, java.nio.charset.StandardCharsets.UTF_8)
                .replace("\ufeff", "")
                .trim()
                .startsWith("#EXTM3U");
    }

    private static HlsList read(InputStream in, String address) throws IOException {
        return HlsList.read(new TextLines(new Limited(in, LONGEST_LIST)), address);
    }

    /** The name ending for the content, or null if it is none that can be played. */
    static String extension(byte[] start) {
        if (start.length < 4) return null;
        int first = start[0] & 0xff, second = start[1] & 0xff;
        String text = new String(start, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (first == 0x47) return "ts";
        if (text.startsWith("ftyp", 4) || text.startsWith("styp", 4) || text.startsWith("moof", 4))
            return "mp4";
        if (first == 0x1a && second == 0x45) return "mkv";
        if (text.startsWith("FLV")) return "flv";
        if (text.startsWith("OggS")) return "ogg";
        if (first == 0xff && (second & 0xf6) == 0xf0) return "aac";
        if (text.startsWith("ID3")) return "mp3";
        if (first == 0xff && (second & 0xe0) == 0xe0) return "mp3";
        // Program streams, which receivers and older servers send.
        if (first == 0 && second == 0 && start[2] == 1) return "mpg";
        return null;
    }

    private void direct(InputStream in, byte[] start, Target target, Task task)
            throws IptvException {
        if (start.length == 0) throw new IptvException(Reason.EMPTY);
        String extension = extension(start);
        if (extension == null) throw new IptvException(Reason.WRONG_FORMAT);
        begin(target, extension);
        Scrambling scrambling = extension.equals("ts") ? new Scrambling() : null;
        copy(in, target, scrambling, task);
    }

    private static void copy(InputStream in, Target target, Scrambling scrambling, Task task)
            throws IptvException {
        byte[] buffer = new byte[BUFFER];
        while (true) {
            int read;
            try {
                read = in.read(buffer, 0, buffer.length);
            } catch (IOException failure) {
                throw known(failure);
            }
            if (read < 0) return;
            if (scrambling != null && scrambling.found(buffer, 0, read))
                throw new IptvException(Reason.PROTECTED);
            write(target, buffer, read);
            task.check();
        }
    }

    private static void begin(Target target, String extension) throws IptvException {
        try {
            target.begin(extension);
        } catch (IOException full) {
            throw new IptvException(Reason.STORAGE);
        }
    }

    private static void write(Target target, byte[] data, int count) throws IptvException {
        try {
            target.write(data, 0, count);
        } catch (IptvException known) {
            throw known;
        } catch (IOException full) {
            throw new IptvException(Reason.STORAGE);
        }
    }

    /** Asks for the list again and again and copies what is new, until it ends. */
    private void follow(String address, HlsList first, Target target, Task task)
            throws IptvException {
        HlsList list = first;
        Position position = new Position(target);
        boolean known = address.equals(followed) && contains(list, next);
        followed = address;
        if (!known) next = list.segments().isEmpty() ? 0 : beginning(list);
        while (true) {
            // Numbers that jump back belong to a server that has started again.
            if (!list.segments().isEmpty() && last(list) < next - 1) next = beginning(list);
            boolean news = false;
            for (HlsList.Segment segment : list.segments()) {
                if (segment.number() < next) continue;
                segment(segment, position, task);
                next = segment.number() + 1;
                news = true;
            }
            if (list.complete()) return;
            pause(news ? 500L * list.seconds() : 250L * list.seconds(), task);
            Http.Answer answer = ask(address, LONGEST_LIST, task);
            try (InputStream in = answer.body()) {
                list = read(in, answer.address());
            } catch (IOException failure) {
                throw known(failure);
            }
        }
    }

    private static boolean contains(HlsList list, long number) {
        return !list.segments().isEmpty()
                && list.segments().get(0).number() <= number
                && last(list) >= number - 1;
    }

    private static long last(HlsList list) {
        return list.segments().get(list.segments().size() - 1).number();
    }

    private static long beginning(HlsList list) {
        long start = list.segments().get(0).number();
        return list.complete() ? start : Math.max(start, last(list) + 1 - BEHIND);
    }

    private static void pause(long milliseconds, Task task) throws IptvException {
        for (long left = Math.max(300, milliseconds); left > 0; left -= PIECE) {
            task.check();
            try {
                Thread.sleep(Math.min(PIECE, left));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new IptvException(Reason.CANCELLED);
            }
        }
        task.check();
    }

    /** What has been written to the file so far. */
    private static final class Position {
        final Target target;
        final Scrambling scrambling = new Scrambling();
        HlsList.Part header;
        boolean begun;

        Position(Target target) {
            this.target = target;
        }
    }

    /** One that is missing is tried again once and then left out. */
    private void segment(HlsList.Segment segment, Position position, Task task)
            throws IptvException {
        try {
            fetch(segment, position, task);
        } catch (IptvException failure) {
            boolean gap =
                    failure.reason() == Reason.SERVER_ERROR && failed == segment.number();
            failed = segment.number();
            if (!gap) throw failure;
        }
    }

    private void fetch(HlsList.Segment segment, Position position, Task task)
            throws IptvException {
        if (segment.header() != null && !segment.header().equals(position.header)) {
            byte[] header = bytes(segment.header(), LONGEST_HEADER, task);
            if (header.length < 8 || locked(header)) throw new IptvException(Reason.PROTECTED);
            begin(position.target, "mp4");
            write(position.target, header, header.length);
            position.begun = true;
            position.header = segment.header();
        }
        HlsList.Part part = segment.part();
        try (InputStream in = open(part, LONGEST_SEGMENT, task)) {
            InputStream plain =
                    segment.key() == null ? in : new Decrypted(in, cipher(segment, task));
            PushbackInputStream content = new PushbackInputStream(plain, PIECE);
            byte[] start = start(content);
            if (!position.begun) {
                String extension = extension(start);
                if (extension == null) throw new IptvException(Reason.WRONG_FORMAT);
                begin(position.target, extension);
                position.begun = true;
            }
            copy(content, position.target, position.scrambling, task);
        } catch (IOException failure) {
            throw known(failure);
        }
    }

    private InputStream open(HlsList.Part part, long most, Task task) throws IptvException {
        Map<String, String> sent = headers(part.address());
        if (part.length() == 0) return http.open(part.address(), sent, most, task);
        Map<String, String> ranged = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        ranged.putAll(sent);
        ranged.put("Range", "bytes=" + part.from() + "-" + (part.from() + part.length() - 1));
        return http.open(part.address(), ranged, most, task);
    }

    private byte[] bytes(HlsList.Part part, int most, Task task) throws IptvException {
        try (InputStream in = open(part, most, task)) {
            ByteArrayOutputStream result = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer, 0, buffer.length)) >= 0; )
                result.write(buffer, 0, read);
            return result.toByteArray();
        } catch (IOException failure) {
            throw known(failure);
        }
    }

    /** Whether the header of the fragments tells about encryption for licensed players. */
    private static boolean locked(byte[] header) {
        String text = new String(header, java.nio.charset.StandardCharsets.ISO_8859_1);
        return text.contains("encv") || text.contains("enca") || text.contains("pssh");
    }

    private Cipher cipher(HlsList.Segment segment, Task task) throws IptvException {
        String address = segment.key().address();
        byte[] key = keys.get(address);
        if (key == null) {
            key = bytes(new HlsList.Part(address, 0, 0), 1024, task);
            if (key.length != 16) throw new IptvException(Reason.DAMAGED);
            // Keys change every few minutes.
            if (keys.size() > 20) keys.clear();
            keys.put(address, key);
        }
        byte[] start = segment.key().iv();
        if (start == null) {
            start = new byte[16];
            for (int i = 0; i < 8; i++) start[15 - i] = (byte) (segment.number() >>> 8 * i);
        }
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(
                    Cipher.DECRYPT_MODE,
                    new SecretKeySpec(key, "AES"),
                    new IvParameterSpec(start));
            return cipher;
        } catch (GeneralSecurityException impossible) {
            throw new IptvException(Reason.DAMAGED);
        }
    }

    /** Java's own class hides a damaged end. */
    private static final class Decrypted extends InputStream {
        private final InputStream in;
        private final Cipher cipher;
        private final byte[] read = new byte[BUFFER];
        private byte[] plain = new byte[0];
        private int place;
        private boolean end;

        Decrypted(InputStream in, Cipher cipher) {
            this.in = in;
            this.cipher = cipher;
        }

        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }

        public int read(byte[] to, int from, int size) throws IOException {
            while (place == plain.length) if (!more()) return -1;
            int count = Math.min(size, plain.length - place);
            System.arraycopy(plain, place, to, from, count);
            place += count;
            return count;
        }

        private boolean more() throws IOException {
            if (end) return false;
            int count = in.read(read, 0, read.length);
            byte[] next;
            try {
                next = count < 0 ? cipher.doFinal() : cipher.update(read, 0, count);
            } catch (GeneralSecurityException damaged) {
                throw new IptvException(Reason.DAMAGED);
            }
            end = count < 0;
            plain = next == null ? new byte[0] : next;
            place = 0;
            return true;
        }
    }

    /** Ends with an error instead of filling the memory. */
    private static final class Limited extends FilterInputStream {
        private long left;

        Limited(InputStream in, long most) {
            super(in);
            left = most;
        }

        public int read(byte[] to, int from, int size) throws IOException {
            int read = super.read(to, from, size);
            left -= Math.max(0, read);
            if (left < 0) throw new IptvException(Reason.TOO_LARGE);
            return read;
        }
    }
}
