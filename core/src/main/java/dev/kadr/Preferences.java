package dev.kadr;

import java.util.Arrays;

/** The preferences of the player itself. Other features declare theirs next to their own code. */
public final class Preferences {
    private Preferences() {}

    /** Seconds per skip button, key or double tap. */
    public static final Setting.Range SKIP = Setting.range("skip", 5, 60, 5, 10);

    public static final Setting.Choice<Float> SPEED =
            Setting.choice(
                    "speed",
                    Arrays.asList(
                            .25f, .5f, .75f, .9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f, 4f),
                    1f);
    public static final Setting.Choice<Aspect> SCALE =
            Setting.choice(
                    "scale",
                    Arrays.asList(
                            Aspect.FIT,
                            Aspect.CROP,
                            Aspect.STRETCH,
                            Aspect.RATIO_16_9,
                            Aspect.RATIO_4_3,
                            Aspect.RATIO_1_1,
                            Aspect.RATIO_2_1,
                            Aspect.RATIO_21_9,
                            Aspect.RATIO_235_1,
                            Aspect.ORIGINAL,
                            Aspect.CUSTOM),
                    Aspect.FIT);

    /** How often a lost stream is opened again before giving up. */
    public static final Setting.Range RECONNECT =
            Setting.range("reconnect", 1, 20, 1, Reconnect.ATTEMPTS);

    /** Read both through {@link Decoder}. */
    public static final Setting<Boolean> HARDWARE = Setting.toggle("hardware", true);

    public static final Setting<Boolean> HARDWARE_FALLBACK =
            Setting.toggle("hardware.fallback", true);
    public static final Setting<Boolean> BACKGROUND = Setting.toggle("background", false);
    /** Leaving the app shrinks the player instead of stopping it. */
    public static final Setting<Boolean> AUTO_PIP = Setting.toggle("auto_pip", true);

    /** Going back to the library shrinks the player instead of stopping it. */
    public static final Setting<Boolean> MINI_PLAYER = Setting.toggle("mini_player", true);

    public static final Setting<Boolean> RESUME = Setting.toggle("resume", true);
    public static final Setting<Boolean> REMEMBER = Setting.toggle("remember", true);
    public static final Setting.Choice<Sort> SORT =
            Setting.choice("sort", Arrays.asList(Sort.values()), Sort.RECENT);

    /** A language tag; empty follows the system. */
    public static final Setting.Choice<String> LANGUAGE =
            Setting.choice(
                    "language",
                    Arrays.asList("", "en", "de", "es", "fr", "it", "pl", "tr", "ru", "uk", "ar"),
                    "");
}
