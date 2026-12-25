package dev.kadr;

/** Who turns the stream into pictures. */
public enum Decoder {
    /** The hardware, and software where that does not work. */
    AUTO,
    HARDWARE,
    SOFTWARE;

    public static Decoder of(Settings settings) {
        if (!settings.get(Preferences.HARDWARE)) return SOFTWARE;
        return settings.get(Preferences.HARDWARE_FALLBACK) ? AUTO : HARDWARE;
    }

    public void save(Settings settings) {
        settings.set(Preferences.HARDWARE, this != SOFTWARE);
        settings.set(Preferences.HARDWARE_FALLBACK, this != HARDWARE);
    }
}
