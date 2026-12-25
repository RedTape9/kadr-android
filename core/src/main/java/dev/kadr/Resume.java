package dev.kadr;

/** What happens with a video that was left halfway. */
public enum Resume {
    CONTINUE,
    ASK,
    START;

    public static Resume of(Settings settings) {
        if (!settings.get(Preferences.RESUME)) return START;
        return settings.get(EpisodePreferences.ASK) ? ASK : CONTINUE;
    }

    public void save(Settings settings) {
        settings.set(Preferences.RESUME, this != START);
        settings.set(EpisodePreferences.ASK, this == ASK);
    }
}
