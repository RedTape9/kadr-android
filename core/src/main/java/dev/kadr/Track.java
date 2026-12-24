package dev.kadr;

/** One elementary stream of the current media; unknown numbers are 0 and unknown texts empty. */
public record Track(
        Kind kind,
        int id,
        String name,
        String language,
        String codec,
        int bitrate,
        int channels,
        int sampleRate,
        int width,
        int height,
        float frameRate) {
    public static final int NONE = -1;

    public enum Kind {
        AUDIO,
        VIDEO,
        SUBTITLE
    }

    public Track {
        name = name == null ? "" : name;
        language = language == null ? "" : language;
        codec = codec == null ? "" : codec;
    }

    public Track(Kind kind, int id, String name) {
        this(kind, id, name, "", "", 0, 0, 0, 0, 0, 0);
    }
}
