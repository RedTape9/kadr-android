package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.math.BigInteger;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * The smallest piece that devices exchange as a whole, such as one favourite.
 *
 * @param type and id tell what it is about, on every device in the same way
 * @param data consists of the types {@link Json} knows
 * @param time of the change in milliseconds if the app has kept it, otherwise 0
 */
public record SyncItem(String type, String id, Object data, long time) {
    public SyncItem {
        // The same form as after reading, so that items can be compared.
        data = Json.read(Json.write(data));
    }

    public SyncItem(String type, String id, Object data) {
        this(type, id, data, 0);
    }

    /** Names the item without saying anything about it. */
    String key() {
        return hash(type + "\n" + id);
    }

    String fingerprint() {
        return hash(Json.write(data));
    }

    public static String hash(String text) {
        try {
            byte[] sum = MessageDigest.getInstance("SHA-256").digest(text.getBytes(UTF_8));
            return String.format(
                    Locale.ROOT, "%032x", new BigInteger(1, Arrays.copyOf(sum, 16)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    @Override
    public String toString() {
        return "SyncItem " + type;
    }
}
