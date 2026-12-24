package dev.kadr;

/**
 * A programme guide.
 *
 * @param source the IPTV source that named it and whose channels it is limited to, or 0 if the
 *     user has added it for all channels
 * @param priority lower numbers come first
 * @param shiftMinutes to be added to all times
 * @param updated time of the last successful update, or 0
 */
record GuideInfo(
        long id, long source, String name, int priority, int shiftMinutes, long updated) {}
