package dev.kadr.iptv;

/**
 * A part of a channel's day. Unlike programmes, slots follow each other without gap or overlap.
 *
 * @param programme null if nothing is known about this time
 */
public record Slot(long start, long stop, Programme programme) {
    public boolean empty() {
        return programme == null;
    }
}
