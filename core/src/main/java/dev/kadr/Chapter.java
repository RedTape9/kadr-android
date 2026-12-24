package dev.kadr;

/**
 * @param name empty if the media does not name its chapters
 */
public record Chapter(String name, long start, long duration) {
    public Chapter {
        name = name == null ? "" : name;
    }
}
