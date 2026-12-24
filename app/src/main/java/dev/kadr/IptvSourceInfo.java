package dev.kadr;

import dev.kadr.iptv.Account;
import dev.kadr.iptv.XtreamSource;

/**
 * @param updated time of the last successful update, or 0
 * @param skipped damaged entries of that update
 * @param format only matters for {@link IptvType#XTREAM}
 * @param account as of the last attempt to update, or null if there is none
 */
record IptvSourceInfo(
        long id,
        String name,
        IptvType type,
        long updated,
        int skipped,
        XtreamSource.Format format,
        Account account) {}
