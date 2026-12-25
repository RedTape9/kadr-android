package dev.kadr;

import java.util.Arrays;

/** Backups leave out keys that begin with "lock", so a file cannot open the app. */
public final class LockPreferences {
    private LockPreferences() {}

    public static final Setting<Boolean> APP = Setting.toggle("lock_app", false);

    /** Seconds the app may be in the background before it locks. */
    public static final Setting.Choice<Integer> DELAY =
            Setting.choice("lock_delay", Arrays.asList(0, 30, 60, 300, 900), 30);

    public static final Setting<Boolean> BIOMETRIC = Setting.toggle("lock_biometric", true);

    /** Hides the content in the overview of recent apps. */
    public static final Setting<Boolean> RECENTS = Setting.toggle("lock_recents", false);
}
