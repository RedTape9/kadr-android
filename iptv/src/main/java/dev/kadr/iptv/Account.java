package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.util.Locale;

/**
 * State of an access as the provider reports it.
 *
 * @param status in the provider's words, such as Active, Trial, Expired, Banned or Disabled
 * @param expires in milliseconds since 1970, or 0 if it is unlimited or unknown
 * @param connections allowed at the same time, or 0 if unknown
 * @param used connections in use now
 */
public record Account(String status, long expires, int connections, int used) {
    /** Fails if nothing can be played with this account. */
    public void check() throws IptvException {
        switch (status.toLowerCase(Locale.ROOT)) {
            case "expired" -> throw new IptvException(Reason.EXPIRED);
            case "banned", "disabled", "blocked" -> throw new IptvException(Reason.BLOCKED);
            default -> {}
        }
    }
}
