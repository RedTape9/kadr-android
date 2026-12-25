package dev.kadr;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.io.IOException;
import java.security.*;
import java.util.Arrays;

import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Encrypts with AES/GCM under a key that never leaves the Android Keystore. The name of a value is
 * authenticated as well, so values cannot be swapped. All methods may take a while.
 */
final class KeystoreSecrets implements SecretStore {
    interface Keys {
        SecretKey get() throws GeneralSecurityException, IOException;
    }

    private static final String ALIAS = "kadr-secrets";
    private static final String CIPHER = "AES/GCM/NoPadding";
    private static final int TAG_BITS = 128;
    private final SharedPreferences values;
    private final Keys keys;

    KeystoreSecrets(Context context) {
        this(context, KeystoreSecrets::key);
    }

    KeystoreSecrets(Context context, Keys keys) {
        values = context.getSharedPreferences("secrets", Context.MODE_PRIVATE);
        this.keys = keys;
    }

    private static synchronized SecretKey key() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.getKey(ALIAS, null) instanceof SecretKey known) return known;
        KeyGenerator generator =
                KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(
                new KeyGenParameterSpec.Builder(
                                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build());
        return generator.generateKey();
    }

    public void put(String name, String value) {
        byte[] sealed;
        try {
            Cipher cipher = Cipher.getInstance(CIPHER);
            // The Keystore insists on choosing the initialization vector itself.
            cipher.init(Cipher.ENCRYPT_MODE, keys.get());
            cipher.updateAAD(name.getBytes(UTF_8));
            byte[] text = cipher.doFinal(value.getBytes(UTF_8));
            byte[] iv = cipher.getIV();
            sealed = new byte[1 + iv.length + text.length];
            sealed[0] = (byte) iv.length;
            System.arraycopy(iv, 0, sealed, 1, iv.length);
            System.arraycopy(text, 0, sealed, 1 + iv.length, text.length);
        } catch (GeneralSecurityException | IOException | RuntimeException failure) {
            throw new IllegalStateException(report("encrypt", failure));
        }
        String encoded = Base64.encodeToString(sealed, Base64.NO_WRAP);
        if (!values.edit().putString(name, encoded).commit())
            throw new IllegalStateException("Secret was not written");
    }

    public String get(String name) {
        String encoded = values.getString(name, null);
        if (encoded == null) return null;
        try {
            byte[] sealed = Base64.decode(encoded, Base64.NO_WRAP);
            int start = 1 + sealed[0];
            Cipher cipher = Cipher.getInstance(CIPHER);
            byte[] iv = Arrays.copyOfRange(sealed, 1, start);
            cipher.init(Cipher.DECRYPT_MODE, keys.get(), new GCMParameterSpec(TAG_BITS, iv));
            cipher.updateAAD(name.getBytes(UTF_8));
            return new String(cipher.doFinal(sealed, start, sealed.length - start), UTF_8);
        } catch (GeneralSecurityException | IOException | RuntimeException failure) {
            report("decrypt", failure);
            return null;
        }
    }

    @Override
    public boolean contains(String name) {
        return values.contains(name);
    }

    public void remove(String name) {
        values.edit().remove(name).commit();
    }

    private static String report(String action, Exception failure) {
        String message = "Could not " + action + ": " + failure.getClass().getSimpleName();
        Log.w("Kadr", message);
        return message;
    }
}
