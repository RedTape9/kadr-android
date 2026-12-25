package dev.kadr;

/** How everything sounds, until it is changed again. */
public final class SoundPreferences {
    private SoundPreferences() {}

    /** Whether the volume may exceed the original level. */
    public static final Setting<Boolean> BOOST = Setting.toggle("boost", false);

    /** In percent of the original level. */
    public static final Setting.Range VOLUME =
            Setting.range("volume", 100, MediaEngine.MAX_VOLUME, 5, 100);

    public static final Setting<Boolean> NIGHT = Setting.toggle("night_mode", false);
    public static final Setting.Range BALANCE = Setting.range("balance", -100, 100, 5, 0);
    public static final Setting<Boolean> MONO = Setting.toggle("mono", false);
    public static final Setting<Boolean> PASSTHROUGH = Setting.toggle("passthrough", false);
    static final Setting<Boolean> EQUALIZER_ON = Setting.toggle("equalizer_on", false);
    static final Setting<String> EQUALIZER = Setting.text("equalizer", "", 200);
}
