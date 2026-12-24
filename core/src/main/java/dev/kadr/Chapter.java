package dev.kadr;

import java.util.List;

/**
 * @param name empty if the media does not name its chapters
 */
public record Chapter(String name, long start, long duration) {
    public Chapter {
        name = name == null ? "" : name;
    }

    /** Index of the chapter at a time, or -1. */
    public static int at(List<Chapter> chapters, long time) {
        int found = -1;
        for (int i = 0; i < chapters.size(); i++) if (chapters.get(i).start() <= time) found = i;
        return found;
    }
}
