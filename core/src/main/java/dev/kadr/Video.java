package dev.kadr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * @param seen rises with every import or playback, so the highest value is the most recent video
 */
public record Video(
        String uri,
        String title,
        long position,
        long duration,
        boolean favorite,
        List<Long> marks,
        long seen) {
    public Video {
        marks = Collections.unmodifiableList(new ArrayList<>(marks));
    }

    Video withProgress(long position, long duration, long seen) {
        return new Video(uri, title, position, duration, favorite, marks, seen);
    }

    Video withFavorite(boolean favorite) {
        return new Video(uri, title, position, duration, favorite, marks, seen);
    }

    Video withMarks(List<Long> marks) {
        return new Video(uri, title, position, duration, favorite, marks, seen);
    }
}
