package dev.kadr;

/** Preferences that only matter on a television. */
public final class TvPreferences {
    private TvPreferences() {}

    /** Whether started videos appear on the home screen, outside of this app. */
    public static final Setting<Boolean> HOME = Setting.toggle("tv.home", true);
}
