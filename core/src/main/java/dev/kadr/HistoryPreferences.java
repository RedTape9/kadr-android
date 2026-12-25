package dev.kadr;

/** What is recorded about watching. */
public final class HistoryPreferences {
    /** Nothing at all while this is on. */
    public static final Setting<Boolean> INCOGNITO = Setting.toggle("incognito", false);

    /** Whether what was watched is exchanged with Trakt. */
    public static final Setting<Boolean> TRAKT = Setting.toggle("trakt", false);

    private HistoryPreferences() {}
}
