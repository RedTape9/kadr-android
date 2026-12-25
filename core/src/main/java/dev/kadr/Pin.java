package dev.kadr;

import java.security.*;
import java.security.spec.InvalidKeySpecException;
import java.util.Base64;
import java.util.function.LongSupplier;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * One PIN for everything that only grown-ups or the owner may do. Checking takes a moment on
 * purpose, so it does not belong on the main thread. Safe to use from any thread.
 */
public final class Pin {
    public static final int SHORTEST = 4, LONGEST = 12;
    /** Wrong attempts before the first pause. */
    static final int FREE = 5;

    private static final long FIRST_PAUSE = 30_000, LONGEST_PAUSE = 3_600_000;
    private static final int ITERATIONS = 120_000, SALT_BYTES = 16, HASH_BITS = 256;
    private static final String PIN = "pin", FAILURES = "failures", FAILED_AT = "failed_at";

    /** Must not be cleared together with other settings. Writes have to last at once. */
    public interface Store {
        String read(String key);

        /** Null removes the key. */
        void write(String key, String value);
    }

    private final Store store;
    private final LongSupplier clock;

    /**
     * @param clock the time of day in milliseconds, which survives a restart of the device
     */
    public Pin(Store store, LongSupplier clock) {
        this.store = store;
        this.clock = clock;
    }

    public static boolean valid(String pin) {
        return pin.matches("[0-9]{" + SHORTEST + "," + LONGEST + "}");
    }

    public synchronized boolean exists() {
        return store.read(PIN) != null;
    }

    /** Whoever calls this has asked for the old PIN before. */
    public synchronized void set(String pin) {
        if (!valid(pin)) throw new IllegalArgumentException("Not a PIN");
        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);
        Base64.Encoder text = Base64.getEncoder();
        store.write(
                PIN,
                ITERATIONS
                        + ":"
                        + text.encodeToString(salt)
                        + ":"
                        + text.encodeToString(hash(pin, salt, ITERATIONS)));
        forgive();
    }

    public synchronized void clear() {
        store.write(PIN, null);
        forgive();
    }

    /** Always false during a pause, even for the right PIN. */
    public synchronized boolean check(String pin) {
        String saved = store.read(PIN);
        if (saved == null || waiting() > 0) return false;
        // Counted before comparing, so that closing the app does not help.
        store.write(FAILURES, String.valueOf(failures() + 1));
        store.write(FAILED_AT, String.valueOf(clock.getAsLong()));
        if (!matches(pin, saved)) return false;
        forgive();
        return true;
    }

    private static boolean matches(String pin, String saved) {
        String[] parts = saved.split(":");
        try {
            byte[] salt = Base64.getDecoder().decode(parts[1]);
            byte[] expected = Base64.getDecoder().decode(parts[2]);
            byte[] actual = hash(pin, salt, Integer.parseInt(parts[0]));
            return valid(pin) && MessageDigest.isEqual(expected, actual);
        } catch (IllegalArgumentException | IndexOutOfBoundsException damaged) {
            return false;
        }
    }

    private static byte[] hash(String pin, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, iterations, HASH_BITS);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();
        } catch (NoSuchAlgorithmException | InvalidKeySpecException missing) {
            throw new IllegalStateException(missing);
        } finally {
            spec.clearPassword();
        }
    }

    /** Milliseconds until the next attempt counts; 0 if it may be made now. */
    public synchronized long waiting() {
        int over = failures() - FREE;
        if (over < 0) return 0;
        long pause = Math.min(LONGEST_PAUSE, FIRST_PAUSE << Math.min(over, 10));
        long passed = clock.getAsLong() - number(FAILED_AT);
        if (passed < 0) {
            // Someone has turned back the clock.
            store.write(FAILED_AT, String.valueOf(clock.getAsLong()));
            passed = 0;
        }
        return Math.max(0, pause - passed);
    }

    private int failures() {
        return (int) number(FAILURES);
    }

    private long number(String key) {
        String saved = store.read(key);
        return saved == null ? 0 : Long.parseLong(saved);
    }

    private void forgive() {
        store.write(FAILURES, null);
        store.write(FAILED_AT, null);
    }
}
