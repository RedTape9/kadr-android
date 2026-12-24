package dev.kadr;

/**
 * @param updated time of the last successful update, or 0
 * @param skipped damaged entries of that update
 */
record IptvSourceInfo(
        long id, String name, IptvType type, long updated, int skipped) {}
