package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.math.BigInteger;
import java.util.*;

/**
 * What a provider says in {@code #KODIPROP} lines about the licence of a protected stream. Only the
 * official ways of Android are supported; nothing here takes keys out of a stream.
 *
 * @param license address of the licence server, or empty
 * @param keys for ClearKey, by the number of the key; both in hexadecimal digits
 */
record Protection(Kind kind, String license, Map<String, String> headers, Map<String, String> keys) {
    enum Kind {
        WIDEVINE,
        CLEARKEY
    }

    private static final String TYPE = "inputstream.adaptive.license_type";
    private static final String KEY = "inputstream.adaptive.license_key";

    /** Null if the stream is not protected or in a way that is not supported. */
    static Protection of(Map<String, String> properties) {
        String type = properties.getOrDefault(TYPE, "").trim().toLowerCase(Locale.ROOT);
        String key = properties.getOrDefault(KEY, "").trim();
        return switch (type) {
            case "com.widevine.alpha" -> widevine(key);
            case "org.w3.clearkey", "clearkey" -> clearkey(key);
            default -> null;
        };
    }

    /** Address, headers, form of the request and of the answer, separated by |. */
    private static Protection widevine(String key) {
        String[] parts = key.split("\\|", -1);
        if (!parts[0].matches("(?i)https?://[^\\s/].*")) return null;
        // Other forms need their own request, which this study leaves out.
        if (parts.length > 2 && !parts[2].isEmpty() && !parts[2].equals("R{SSM}")) return null;
        Map<String, String> headers = new LinkedHashMap<>();
        if (parts.length > 1)
            for (String header : parts[1].split("&")) {
                int at = header.indexOf('=');
                if (at > 0) headers.put(decode(header.substring(0, at)), decode(header.substring(at + 1)));
            }
        return new Protection(Kind.WIDEVINE, parts[0], headers, Map.of());
    }

    private static String decode(String text) {
        try {
            return java.net.URLDecoder.decode(text, "UTF-8").replaceAll("[\\r\\n]", "");
        } catch (java.io.UnsupportedEncodingException | IllegalArgumentException plain) {
            return text;
        }
    }

    private static Protection clearkey(String key) {
        if (key.matches("(?i)https?://[^\\s/].*"))
            return new Protection(Kind.CLEARKEY, key, Map.of(), Map.of());
        Map<String, String> keys = new LinkedHashMap<>();
        for (String pair : key.split(",")) {
            String[] parts = pair.trim().toLowerCase(Locale.ROOT).split(":");
            if (parts.length != 2 || !parts[0].matches("[0-9a-f]{32}") || !parts[1].matches("[0-9a-f]{32}"))
                return null;
            keys.put(parts[0], parts[1]);
        }
        return new Protection(Kind.CLEARKEY, "", Map.of(), keys);
    }

    UUID[] keyIds() {
        return keys.keySet().stream()
                .map(
                        id ->
                                new UUID(
                                        Long.parseUnsignedLong(id.substring(0, 16), 16),
                                        Long.parseUnsignedLong(id.substring(16), 16)))
                .toArray(UUID[]::new);
    }

    /** The answer a licence server would give, in the form the ClearKey standard defines. */
    byte[] answer() {
        StringJoiner entries = new StringJoiner(",", "{\"keys\":[", "],\"type\":\"temporary\"}");
        keys.forEach(
                (id, key) ->
                        entries.add(
                                "{\"kty\":\"oct\",\"kid\":\"" + base64(id) + "\",\"k\":\"" + base64(key) + "\"}"));
        return entries.toString().getBytes(UTF_8);
    }

    private static String base64(String hex) {
        byte[] number = new BigInteger("01" + hex, 16).toByteArray();
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(Arrays.copyOfRange(number, 1, number.length));
    }

    @Override
    public String toString() {
        return "Protection " + kind;
    }
}
