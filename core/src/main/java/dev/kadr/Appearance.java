package dev.kadr;

/** Whether areas are light or dark. The names are stored. */
public enum Appearance {
    /** As the device is set. */
    SYSTEM,
    LIGHT,
    DARK,
    /** Black areas stay switched off on OLED screens. */
    BLACK;

    /** What is really shown, which is never {@link #SYSTEM}. */
    public Appearance shown(boolean night) {
        if (this != SYSTEM) return this;
        return night ? DARK : LIGHT;
    }
}
