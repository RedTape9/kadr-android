package dev.kadr;

import dev.kadr.iptv.XtreamAccess;
import dev.kadr.iptv.XtreamSource;

import java.util.Map;

/**
 * A source to be added.
 *
 * @param text the list itself for {@link IptvType#M3U_TEXT}, otherwise null
 * @param format only matters for {@link IptvType#XTREAM}
 */
record IptvDraft(
        IptvType type, String name, IptvAccess access, String text, XtreamSource.Format format) {
    private IptvDraft(IptvType type, String name, IptvAccess access, String text) {
        this(type, name, access, text, XtreamSource.Format.TS);
    }

    static IptvDraft address(String name, IptvAccess access) {
        return new IptvDraft(IptvType.M3U_ADDRESS, name, access, null);
    }

    static IptvDraft file(String name, String address) {
        return new IptvDraft(IptvType.M3U_FILE, name, new IptvAccess(address), null);
    }

    /** A file that can only be read now, such as one shared by another app. */
    static IptvDraft once(String name, String address) {
        return new IptvDraft(IptvType.M3U_TEXT, name, new IptvAccess(address), null);
    }

    static IptvDraft text(String name, String text) {
        return new IptvDraft(IptvType.M3U_TEXT, name, new IptvAccess(""), text);
    }

    /** The access must fit the type: server, and user and password if there are any. */
    static IptvDraft server(IptvType type, String name, IptvAccess access) {
        return new IptvDraft(type, name, access, null);
    }

    /**
     * @param access from what was typed, or from {@link XtreamAccess#parse} if the address of a
     *     list turns out to belong to such an account
     * @param headers to send with every request, such as User-Agent
     */
    static IptvDraft xtream(
            String name,
            XtreamAccess access,
            Map<String, String> headers,
            XtreamSource.Format format) {
        return new IptvDraft(
                IptvType.XTREAM,
                name,
                new IptvAccess(access.server(), access.user(), access.password(), headers),
                null,
                format);
    }

    @Override
    public String toString() {
        return "IptvDraft " + type;
    }
}
