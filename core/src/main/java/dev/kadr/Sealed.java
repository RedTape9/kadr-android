package dev.kadr;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

import javax.crypto.*;
import javax.crypto.spec.*;

/** Text protected with a password: PBKDF2 makes the key, AES-GCM encrypts and detects changes. */
final class Sealed {
    private static final int ROUNDS = 310_000, FEWEST = 100_000, MOST = 2_000_000;
    private static final int KEY = 256, TAG = 128;

    private Sealed() {}

    /**
     * @param purpose has to be the same for opening, so that a file cannot pass for another kind
     */
    static Map<String, Object> seal(String text, char[] password, String purpose) {
        SecureRandom random = new SecureRandom();
        byte[] salt = new byte[16], start = new byte[12];
        random.nextBytes(salt);
        random.nextBytes(start);
        try {
            byte[] data =
                    cipher(Cipher.ENCRYPT_MODE, password, salt, ROUNDS, start, purpose)
                            .doFinal(text.getBytes(StandardCharsets.UTF_8));
            Base64.Encoder base64 = Base64.getEncoder();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("method", "PBKDF2WithHmacSHA256/AES-256-GCM");
            result.put("rounds", (long) ROUNDS);
            result.put("salt", base64.encodeToString(salt));
            result.put("start", base64.encodeToString(start));
            result.put("data", base64.encodeToString(data));
            return result;
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * @throws BackupException for a wrong password or changed data, which look the same
     */
    static String open(Map<?, ?> sealed, char[] password, String purpose)
            throws BackupException {
        long rounds = Json.number(sealed.get("rounds"));
        if (rounds < FEWEST || rounds > MOST)
            throw new BackupException(BackupException.Reason.DAMAGED);
        try {
            Base64.Decoder base64 = Base64.getDecoder();
            byte[] data =
                    cipher(
                                    Cipher.DECRYPT_MODE,
                                    password,
                                    base64.decode(Json.string(sealed.get("salt"))),
                                    (int) rounds,
                                    base64.decode(Json.string(sealed.get("start"))),
                                    purpose)
                            .doFinal(base64.decode(Json.string(sealed.get("data"))));
            return new String(data, StandardCharsets.UTF_8);
        } catch (AEADBadTagException wrong) {
            throw new BackupException(BackupException.Reason.PASSWORD);
        } catch (GeneralSecurityException | IllegalArgumentException damaged) {
            throw new BackupException(BackupException.Reason.DAMAGED);
        }
    }

    private static Cipher cipher(
            int mode, char[] password, byte[] salt, int rounds, byte[] start, String purpose)
            throws GeneralSecurityException {
        PBEKeySpec spec = new PBEKeySpec(password, salt, rounds, KEY);
        byte[] key =
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec)
                        .getEncoded();
        spec.clearPassword();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG, start));
        cipher.updateAAD(purpose.getBytes(StandardCharsets.US_ASCII));
        return cipher;
    }
}
