package dev.kadr;

import dev.kadr.sources.SourceException;

/**
 * One line of the download queue.
 *
 * @param source see {@link Origins}
 * @param reason of a failure, or null
 * @param file address of the document, or empty before it exists
 * @param size -1 if unknown
 * @param version of the file on the server that the copied part belongs to
 */
record Download(
        long id,
        String source,
        String title,
        State state,
        SourceException.Reason reason,
        String file,
        long size,
        long done,
        String version) {
    /** Names are stored, so they must not change. */
    enum State {
        WAITING,
        PAUSED,
        FAILED,
        DONE
    }
}
