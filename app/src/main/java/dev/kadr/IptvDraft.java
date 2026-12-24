package dev.kadr;

/**
 * A source to be added.
 *
 * @param text the list itself for {@link IptvType#M3U_TEXT}, otherwise null
 */
record IptvDraft(IptvType type, String name, IptvAccess access, String text) {
    static IptvDraft address(String name, IptvAccess access) {
        return new IptvDraft(IptvType.M3U_ADDRESS, name, access, null);
    }

    static IptvDraft file(String name, String address) {
        return new IptvDraft(IptvType.M3U_FILE, name, new IptvAccess(address), null);
    }

    static IptvDraft text(String name, String text) {
        return new IptvDraft(IptvType.M3U_TEXT, name, new IptvAccess(""), text);
    }

    @Override
    public String toString() {
        return "IptvDraft " + type;
    }
}
