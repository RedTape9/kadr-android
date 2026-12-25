package dev.kadr.iptv;

import java.io.IOException;

/** Tells what is on. */
public interface Guide {
    /**
     * Streams the guide into the sink. Any exception means that it is incomplete.
     *
     * @return number of damaged entries that were left out
     */
    int load(GuideSink sink, Task task) throws IOException;
}
