package dev.kadr;

/** What may be asked from services on the web. Everything is off until the user turns it on. */
public final class OnlinePreferences {
    public static final Setting<Boolean> TMDB = Setting.toggle("tmdb", false);

    private OnlinePreferences() {}
}
