package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.util.*;

/**
 * Portal of a provider and the MAC address the provider has assigned to the user. The address is
 * the login, so it is only ever used as typed and never made up.
 *
 * @param portal such as http://host/stalker_portal/c, without a slash at the end
 */
public record StalkerAccess(String portal, String mac) {
    /** Never reveals the login in logs. */
    @Override
    public String toString() {
        return "StalkerAccess";
    }

    /** Checks what was typed. */
    public static StalkerAccess of(String portal, String mac) throws IptvException {
        String address = mac.trim().toUpperCase(Locale.ROOT).replace('-', ':');
        if (!address.matches("([0-9A-F]{2}:){5}[0-9A-F]{2}"))
            throw new IptvException(Reason.UNAUTHORIZED);
        return new StalkerAccess(XtreamAccess.server(portal), address);
    }

    /** Folder of the portal, without the page that set-top boxes open. */
    String root() {
        String root = portal.replaceFirst("/[^/]+\\.(html?|php)$", "");
        return root.replaceFirst("/c$", "");
    }

    /** Where the interface may be, the most likely place first. */
    List<String> interfaces() {
        if (portal.endsWith(".php")) return List.of(portal);
        String root = root();
        Set<String> result = new LinkedHashSet<>();
        result.add(root + "/server/load.php");
        result.add(root + "/portal.php");
        if (!root.endsWith("/stalker_portal")) result.add(root + "/stalker_portal/server/load.php");
        return List.copyOf(result);
    }
}
