package dev.kadr;

import java.io.IOException;
import java.util.*;

/** An area of the app whose content is the same on all devices of the user. */
public interface SyncPart {
    /**
     * @param complete false if something could not be read; then nothing counts as removed
     */
    record Content(List<SyncItem> items, boolean complete) {}

    /** Types of items that belong to this part. They are stored, so they must not change. */
    Set<String> types();

    Content collect() throws IOException;

    /**
     * Takes over what another device has changed. Whatever is not allowed here is left out and
     * stays as it is for the other devices.
     *
     * @param changed the earliest change first
     * @param removed as they are on this device
     */
    void apply(List<SyncItem> changed, List<SyncItem> removed) throws IOException;
}
