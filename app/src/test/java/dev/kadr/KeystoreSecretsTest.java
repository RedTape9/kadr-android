package dev.kadr;

import static org.junit.Assert.*;

import android.app.Application;
import android.content.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

import java.security.*;

import javax.crypto.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class KeystoreSecretsTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final SecretKey key = key();
    private final SecretStore secrets = new KeystoreSecrets(context, () -> key);

    private static SecretKey key() {
        try {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            return generator.generateKey();
        } catch (GeneralSecurityException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private SharedPreferences saved() {
        return context.getSharedPreferences("secrets", 0);
    }

    @Test
    public void storesOnlyEncryptedValues() {
        secrets.put("a", "Geheim ключ");
        String first = saved().getString("a", "");
        assertFalse(new String(android.util.Base64.decode(first, 0)).contains("Geheim"));
        assertEquals("Geheim ключ", new KeystoreSecrets(context, () -> key).get("a"));
        secrets.put("a", "Geheim ключ");
        assertNotEquals("Same text must not look the same", first, saved().getString("a", ""));
        secrets.remove("a");
        assertNull(secrets.get("a"));
        assertFalse(saved().contains("a"));
    }

    @Test
    public void swappedDamagedOrForeignValuesAreRefused() {
        secrets.put("a", "one");
        secrets.put("b", "two");
        String a = saved().getString("a", "");
        saved().edit().putString("b", a).putString("c", "AA==").putString("d", "?").commit();
        for (String name : new String[] {"b", "c", "d"}) assertNull(name, secrets.get(name));
        assertNull(new KeystoreSecrets(context, KeystoreSecretsTest::key).get("a"));
        assertEquals("one", secrets.get("a"));
    }

    @Test
    public void withoutKeyNothingIsStoredInPlainText() {
        SecretStore broken =
                new KeystoreSecrets(
                        context,
                        () -> {
                            throw new KeyStoreException("secret");
                        });
        ShadowLog.clear();
        assertThrows(IllegalStateException.class, () -> broken.put("a", "secret"));
        assertTrue(saved().getAll().isEmpty());
        for (var log : ShadowLog.getLogsForTag("Kadr"))
            assertFalse(log.msg, log.msg.contains("secret"));
    }
}
