package dev.kadr.iptv;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Login that does not send the password itself, as TVHeadend asks for by default (RFC 7616). */
final class DigestLogin {
    private static final Pattern FIELD =
            Pattern.compile("([A-Za-z]+)\\s*=\\s*(?:\"([^\"]*)\"|([^\\s,\"]+))");

    private DigestLogin() {}

    static String answer(String challenge, String user, String password, String method, String uri) {
        byte[] random = new byte[8];
        new SecureRandom().nextBytes(random);
        return answer(challenge, user, password, method, uri, hex(random));
    }

    /**
     * @param challenge value of the header WWW-Authenticate
     * @return value of the header Authorization, or null if another kind of login is wanted
     */
    static String answer(
            String challenge,
            String user,
            String password,
            String method,
            String uri,
            String client) {
        if (challenge == null || !challenge.regionMatches(true, 0, "Digest ", 0, 7)) return null;
        Map<String, String> fields = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Matcher found = FIELD.matcher(challenge.substring(7));
        while (found.find())
            fields.put(found.group(1), found.group(2) == null ? found.group(3) : found.group(2));
        String algorithm = fields.getOrDefault("algorithm", "MD5").toUpperCase(Locale.ROOT);
        String name = Map.of("MD5", "MD5", "SHA-256", "SHA-256").get(algorithm);
        String realm = fields.get("realm"), nonce = fields.get("nonce");
        if (name == null || realm == null || nonce == null) return null;
        boolean modern =
                Arrays.asList(fields.getOrDefault("qop", "").split("\\s*,\\s*")).contains("auth");
        String first = hash(name, user + ":" + realm + ":" + password);
        String second = hash(name, method + ":" + uri);
        String response =
                hash(
                        name,
                        modern
                                ? String.join(":", first, nonce, "00000001", client, "auth", second)
                                : String.join(":", first, nonce, second));
        StringBuilder result = new StringBuilder("Digest ");
        field(result, "username", user);
        field(result, "realm", realm);
        field(result, "nonce", nonce);
        field(result, "uri", uri);
        if (fields.containsKey("opaque")) field(result, "opaque", fields.get("opaque"));
        if (modern) {
            result.append("qop=auth, nc=00000001, ");
            field(result, "cnonce", client);
        }
        result.append("algorithm=").append(algorithm).append(", ");
        return result.append("response=\"").append(response).append('"').toString();
    }

    private static void field(StringBuilder to, String name, String value) {
        to.append(name)
                .append("=\"")
                .append(value.replace("\\", "\\\\").replace("\"", "\\\""))
                .append("\", ");
    }

    private static String hash(String algorithm, String text) {
        try {
            return hex(
                    MessageDigest.getInstance(algorithm)
                            .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder();
        for (byte b : bytes) result.append(String.format(Locale.ROOT, "%02x", b));
        return result.toString();
    }
}
