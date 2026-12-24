package dev.kadr;

import dev.kadr.iptv.IptvException;

/** Follows a long operation. Called on the main thread; exactly one of the last two is called. */
interface IptvListener<T> {
    /**
     * @param total -1 if unknown
     */
    default void progress(long bytes, long total) {}

    void done(T result);

    /**
     * @param failure see {@link IptvException#reason}; everything is as it was before
     */
    void failed(IptvException failure);
}
