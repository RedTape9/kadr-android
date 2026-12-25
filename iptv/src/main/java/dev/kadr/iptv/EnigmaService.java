package dev.kadr.iptv;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;

/**
 * A service reference of an Enigma2 box, such as 1:0:19:283D:3FB:1:C00000:0:0:0: for a channel.
 *
 * @param reference the first ten fields with their colons
 * @param address of a stream from the internet, or empty
 * @param name in the reference itself, or empty
 */
record EnigmaService(String reference, String address, String name) {
    private static final int FIELDS = 10;

    /** Null if it is not a reference. */
    static EnigmaService parse(String text) {
        String[] fields = text.split(":", -1);
        if (fields.length < FIELDS) return null;
        StringBuilder reference = new StringBuilder();
        for (int i = 0; i < FIELDS; i++) {
            if (!fields[i].matches("[0-9A-Fa-f]{1,16}")) return null;
            reference.append(fields[i]).append(':');
        }
        String address = fields.length > FIELDS ? decode(fields[FIELDS]) : "";
        String name = fields.length > FIELDS + 1 ? fields[FIELDS + 1] : "";
        return new EnigmaService(
                reference.toString(), address.contains("://") ? address : "", name.trim());
    }

    /** Colons are written as %3a. */
    private static String decode(String text) {
        try {
            return URLDecoder.decode(text.replace("+", "%2B"), "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException damaged) {
            return "";
        }
    }

    private String field(int index) {
        return reference.split(":")[index];
    }

    /** A heading or folder within a bouquet. */
    boolean marker() {
        return (Integer.parseInt(field(1).length() > 6 ? "0" : field(1)) & 0x47) != 0;
    }

    boolean radio() {
        String type = field(2).toUpperCase(java.util.Locale.ROOT);
        return type.equals("2") || type.equals("A");
    }
}
