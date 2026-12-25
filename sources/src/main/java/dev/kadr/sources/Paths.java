package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.ByteArrayOutputStream;

/** Percent encoding for paths, which differs from the one for forms. */
final class Paths {
    private static final String PLAIN = "-._~";

    private Paths() {}

    /** Encodes everything but letters, digits and a few signs. */
    static String encode(String text) {
        StringBuilder result = new StringBuilder();
        for (byte b : text.getBytes(UTF_8)) {
            char c = (char) (b & 0xff);
            boolean plain = c < 128 && (Character.isLetterOrDigit(c) || PLAIN.indexOf(c) >= 0);
            if (plain) result.append(c);
            else result.append(String.format(java.util.Locale.ROOT, "%%%02X", (int) c));
        }
        return result.toString();
    }

    /** Encodes the names between the slashes. */
    static String encodePath(String path) {
        return encode(path).replace("%2F", "/");
    }

    /** Leaves alone what is no valid code. */
    static String decode(String text) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] bytes = text.getBytes(UTF_8);
        for (int i = 0; i < bytes.length; i++) {
            int high = i + 2 < bytes.length && bytes[i] == '%' ? Character.digit(bytes[i + 1], 16) : -1;
            int low = high < 0 ? -1 : Character.digit(bytes[i + 2], 16);
            if (low < 0) result.write(bytes[i]);
            else {
                result.write(high * 16 + low);
                i += 2;
            }
        }
        return new String(result.toByteArray(), UTF_8);
    }

    /** The last part, without a slash at the end. */
    static String name(String path) {
        String trimmed = trim(path);
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }

    /** The folder something is in, with a slash at the end, or empty. */
    static String parent(String path) {
        return path.substring(0, trim(path).lastIndexOf('/') + 1);
    }

    private static String trim(String path) {
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    /** Whether a server tries to lead out of its folder. */
    static boolean climbs(String path) {
        for (String part : path.split("/")) if (decode(part).equals("..")) return true;
        return false;
    }
}
