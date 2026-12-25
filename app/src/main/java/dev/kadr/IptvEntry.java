package dev.kadr;

/**
 * One line of a list. The id is only valid until the next update of the source; to remember an
 * entry, keep kind, source and key and look it up with {@link IptvCatalog#find}.
 *
 * @param group id of the group, or 0
 * @param number the user's or the provider's channel number, or 0
 * @param locked for the active profile
 * @param catchupDays 0 if the channel offers no past programmes
 */
record IptvEntry(
        IptvKind kind,
        long id,
        long source,
        String key,
        String name,
        long group,
        String logo,
        boolean favorite,
        boolean hidden,
        int number,
        boolean radio,
        int catchupDays,
        boolean locked) {
    /** What stays the same after an update. */
    record Name(long source, String key) {}
}
