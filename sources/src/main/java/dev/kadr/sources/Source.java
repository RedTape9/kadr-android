package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.util.List;
import java.util.Set;

/**
 * A place with folders and videos: a network share, a media server or online storage. All methods
 * block and may be called from any thread.
 */
public interface Source {
    enum Capability {
        /** {@link Location#content} is available. */
        DOWNLOAD,
        /** {@link Entry#progress} is filled and {@link #report} has an effect. */
        PROGRESS,
        IMAGES
    }

    /** The id of the topmost folder. */
    String ROOT = "";

    Set<Capability> capabilities();

    /** Folders first, then files, each in the order to show them. */
    List<Entry> list(String folder, Task task) throws SourceException;

    /**
     * @param id of a video
     */
    Location locate(String id, Task task) throws SourceException;

    /**
     * Tells the server how far a video has been watched.
     *
     * @param duration in milliseconds
     */
    default void report(String id, Entry.Progress progress, long duration, Task task)
            throws SourceException {}

    /** Makes the login useless for others, if the server knows how. */
    default void signOut(Task task) throws SourceException {}

    /** Null if there is none. */
    default Content image(String image) {
        return null;
    }
}
