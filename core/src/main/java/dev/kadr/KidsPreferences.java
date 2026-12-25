package dev.kadr;

import java.util.Arrays;

/** How {@link KidsMode} starts and ends. */
public final class KidsPreferences {
    private KidsPreferences() {}

    /** False means {@link CornerCode}. */
    public static final Setting<Boolean> PIN = Setting.toggle("kids_pin", true);

    public static final Setting<Boolean> LOCK_BACK = Setting.toggle("kids_lock_back", true);
    public static final Setting<Boolean> LOCK_VOLUME = Setting.toggle("kids_lock_volume", false);
    public static final Setting.Choice<Integer> MINUTES =
            Setting.choice("kids_minutes", Arrays.asList(0, 10, 15, 20, 30, 45, 60, 90, 120), 0);
    public static final Setting.Choice<Integer> EPISODES =
            Setting.choice("kids_episodes", Arrays.asList(0, 1, 2, 3, 4, 5, 10), 0);
}
