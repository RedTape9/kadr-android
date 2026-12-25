package dev.kadr;

import dev.kadr.sources.SourceException;

/** Receives the result of one request on the main thread. */
interface NetworkListener<T> {
    void done(T value);

    void failed(SourceException failure);
}
