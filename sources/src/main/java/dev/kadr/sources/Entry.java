package dev.kadr.sources;

/**
 * One line of a folder.
 *
 * @param id only means something to its source, which finds the entry with it again later
 * @param size in bytes, or 0 if unknown
 * @param duration in milliseconds, or 0 if unknown
 * @param progress what the server knows about watching it, or null
 * @param image passed to {@link Source#image}, or empty
 */
public record Entry(
        String id,
        String title,
        Kind kind,
        long size,
        long duration,
        Progress progress,
        String image) {
    public enum Kind {
        FOLDER,
        VIDEO,
        SUBTITLE,
        OTHER
    }

    /**
     * @param position in milliseconds
     */
    public record Progress(long position, boolean finished) {}

    public Entry(String id, String title, Kind kind, long size) {
        this(id, title, kind, size, 0, null, "");
    }

    public boolean folder() {
        return kind == Kind.FOLDER;
    }
}
