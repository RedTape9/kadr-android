package dev.kadr.iptv;

import java.io.IOException;
import java.util.List;

/** Receives a programme guide entry by entry, usually all channels first. */
public interface GuideSink {
    /**
     * @param id refers to {@link Programme#channel}
     * @param names spellings of the name, the main one first
     */
    void channel(String id, List<String> names) throws IOException;

    /** Programmes may arrive in any order and for channels that were never announced. */
    void programme(Programme programme) throws IOException;
}
