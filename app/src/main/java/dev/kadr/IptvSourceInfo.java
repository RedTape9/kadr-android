package dev.kadr;

import dev.kadr.iptv.Account;
import dev.kadr.iptv.IptvException;
import dev.kadr.iptv.XtreamSource;

/**
 * @param enabled whether its content is shown and updated
 * @param updated time of the last successful update, or 0
 * @param attempted time of the last update, successful or not
 * @param failure why the last update failed, or null
 * @param skipped damaged entries of the last successful update
 * @param format only matters for {@link IptvType#XTREAM}
 * @param account as of the last attempt to update, or null if there is none
 */
record IptvSourceInfo(
        long id,
        String name,
        IptvType type,
        boolean enabled,
        long updated,
        long attempted,
        IptvException.Reason failure,
        int skipped,
        XtreamSource.Format format,
        Account account,
        IptvOptions options) {
    /** Connections that may be open at the same time, or 0 if unknown. */
    int connections() {
        if (options.connections() > 0) return options.connections();
        return account == null ? 0 : account.connections();
    }

    boolean due(long now) {
        return enabled && type.updatable() && options.due(attempted, now);
    }
}
