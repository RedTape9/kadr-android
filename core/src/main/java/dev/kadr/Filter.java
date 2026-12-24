package dev.kadr;

import java.util.*;

/**
 * Narrows down the library. Also the rule of a dynamic playlist, so the names are stored.
 *
 * @param folder address of a folder of the library; empty for all
 */
public record Filter(
        boolean favorites, Progress progress, Quality quality, Length length, String folder) {
    public enum Progress {
        ANY,
        UNSEEN,
        STARTED,
        FINISHED
    }

    public enum Quality {
        ANY,
        SD,
        HD,
        FULL_HD,
        ULTRA_HD;

        /** The longer side decides, because films are often cut at the top and bottom. */
        static Quality of(int width, int height) {
            int side = Math.max(width, height);
            if (side <= 0) return ANY;
            return side < 1200 ? SD : side < 1800 ? HD : side < 3000 ? FULL_HD : ULTRA_HD;
        }
    }

    public enum Length {
        ANY(0, Integer.MAX_VALUE),
        UNDER_10(0, 10),
        UNDER_30(0, 30),
        FROM_30(30, Integer.MAX_VALUE),
        FROM_60(60, Integer.MAX_VALUE);

        private final int min, max;

        Length(int min, int max) {
            this.min = min;
            this.max = max;
        }

        boolean matches(long millis) {
            double minutes = millis / 60000.0;
            return this == ANY || millis > 0 && minutes >= min && minutes < max;
        }
    }

    public static final Filter NONE =
            new Filter(false, Progress.ANY, Quality.ANY, Length.ANY, "");

    public Filter with(Progress value) {
        return new Filter(favorites, value, quality, length, folder);
    }

    public Filter with(Quality value) {
        return new Filter(favorites, progress, value, length, folder);
    }

    public Filter with(Length value) {
        return new Filter(favorites, progress, quality, value, folder);
    }

    public Filter withFolder(String value) {
        return new Filter(favorites, progress, quality, length, value);
    }

    public Filter withFavorites(boolean value) {
        return new Filter(value, progress, quality, length, folder);
    }

    /** Whether anything besides the favorites is narrowed down. */
    public boolean active() {
        return !withFavorites(false).equals(NONE);
    }

    public boolean matches(Video video, MediaFile file) {
        return (!favorites || video.favorite())
                && (progress == Progress.ANY || progress == progress(video, file))
                && (quality == Quality.ANY || quality == Quality.of(file.width(), file.height()))
                && length.matches(video.duration())
                && (folder.isEmpty() || folder.equals(file.folder()));
    }

    static Progress progress(Video video, MediaFile file) {
        if (video.position() > 0) return Progress.STARTED;
        return file.watched() ? Progress.FINISHED : Progress.UNSEEN;
    }

    /** The folder comes last, because it may contain anything. */
    public String encode() {
        return String.join(
                " ",
                favorites ? "FAVORITES" : "ANY",
                progress.name(),
                quality.name(),
                length.name(),
                folder);
    }

    /** Null for text that is not a filter. */
    public static Filter decode(String text) {
        String[] parts = text == null ? new String[0] : text.split(" ", 5);
        if (parts.length != 5) return null;
        try {
            return new Filter(
                    parts[0].equals("FAVORITES"),
                    Progress.valueOf(parts[1]),
                    Quality.valueOf(parts[2]),
                    Length.valueOf(parts[3]),
                    parts[4]);
        } catch (IllegalArgumentException damaged) {
            return null;
        }
    }
}
