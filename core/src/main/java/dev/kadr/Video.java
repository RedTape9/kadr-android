package dev.kadr;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record Video(
        String uri,
        String title,
        long position,
        long duration,
        boolean favorite,
        List<Long> marks) {
    public Video {
        marks = Collections.unmodifiableList(new ArrayList<>(marks));
    }
}
