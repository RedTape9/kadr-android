package dev.kadr;

import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

import java.util.concurrent.Executor;

/** Asks for fingerprint or face where that is wanted and possible, otherwise for the PIN. */
final class Unlock {
    private Unlock() {}

    /** Without a PIN there is nothing to unlock. */
    static void ask(Screen screen, Runnable action) {
        ask(screen, action, () -> {});
    }

    /**
     * @param cancelled called if the user gives up
     */
    static void ask(Screen screen, Runnable action, Runnable cancelled) {
        boolean wanted = screen.app().settings.get(LockPreferences.BIOMETRIC);
        if (Build.VERSION.SDK_INT >= 28
                && wanted
                && screen.app().pin.exists()
                && possible(screen)) prompt(screen, action, cancelled);
        else new PinDialog(screen).unlock(action, cancelled);
    }

    static boolean possible(Screen screen) {
        if (Build.VERSION.SDK_INT < 28) return false;
        if (Build.VERSION.SDK_INT < 29)
            return screen.getPackageManager()
                    .hasSystemFeature(PackageManager.FEATURE_FINGERPRINT);
        BiometricManager manager = screen.getSystemService(BiometricManager.class);
        return manager != null && enrolled(manager);
    }

    @SuppressWarnings("deprecation")
    @android.annotation.TargetApi(29)
    private static boolean enrolled(BiometricManager manager) {
        int state =
                Build.VERSION.SDK_INT >= 30
                        ? manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                        : manager.canAuthenticate();
        return state == BiometricManager.BIOMETRIC_SUCCESS;
    }

    @android.annotation.TargetApi(28)
    private static void prompt(Screen screen, Runnable action, Runnable cancelled) {
        Executor executor = screen.getMainExecutor();
        DialogInterface.OnClickListener other =
                (dialog, button) -> new PinDialog(screen).unlock(action, cancelled);
        new BiometricPrompt.Builder(screen)
                .setTitle(screen.getString(R.string.lock_locked))
                .setNegativeButton(screen.getString(R.string.lock_use_pin), executor, other)
                .build()
                .authenticate(
                        new CancellationSignal(),
                        executor,
                        new BiometricPrompt.AuthenticationCallback() {
                            @Override
                            public void onAuthenticationSucceeded(
                                    BiometricPrompt.AuthenticationResult result) {
                                action.run();
                            }

                            @Override
                            public void onAuthenticationError(int code, CharSequence reason) {
                                boolean gaveUp =
                                        code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED
                                                || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED;
                                if (screen.isFinishing()) return;
                                if (gaveUp) cancelled.run();
                                else new PinDialog(screen).unlock(action, cancelled);
                            }
                        });
    }
}
