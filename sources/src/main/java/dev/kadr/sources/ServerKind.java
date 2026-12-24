package dev.kadr.sources;

import dev.kadr.sources.SourceException.Reason;

import java.net.URI;
import java.util.*;

/** Everything a {@link Source} can be opened for. Names are stored, so they must not change. */
public enum ServerKind {
    SMB(Access.OPTIONAL, 445, "smb"),
    SFTP(Access.REQUIRED, 22, "sftp"),
    FTP(Access.OPTIONAL, 21, "ftp"),
    /** FTP with TLS on request of the client. */
    FTPS(Access.OPTIONAL, 21, "ftpes", "ftps"),
    WEBDAV(Access.OPTIONAL, 443, "https", "http", "davs", "dav", "webdavs", "webdav"),
    NFS(Access.NONE, 2049, "nfs");

    public enum Access {
        NONE,
        OPTIONAL,
        REQUIRED
    }

    public final Access access;
    private final int port;
    private final List<String> schemes;

    ServerKind(Access access, int port, String... schemes) {
        this.access = access;
        this.port = port;
        this.schemes = Arrays.asList(schemes);
    }

    /**
     * Completes what was typed, such as nas/films or \\nas\films.
     *
     * @return complete and encoded, without a slash at the end
     * @throws SourceException also if it contains a login, which does not belong into addresses
     */
    public String address(String typed) throws SourceException {
        String text = typed.trim().replace('\\', '/');
        int end = text.indexOf("://");
        String scheme = end < 0 ? schemes.get(0) : text.substring(0, end).toLowerCase(Locale.ROOT);
        if (!schemes.contains(scheme)) throw new SourceException(Reason.INVALID_ADDRESS);
        String rest = text.substring(end < 0 ? 0 : end + 3).replaceFirst("^/+", "").replaceFirst("/+$", "");
        int slash = rest.indexOf('/');
        String host = slash < 0 ? rest : rest.substring(0, slash);
        String path = slash < 0 ? "" : Paths.encodePath(Paths.decode(rest.substring(slash)));
        if (!host.matches("([\\p{L}\\p{N}._-]+|\\[[0-9a-fA-F:.%]+\\])(:\\d{1,5})?") || Paths.climbs(path))
            throw new SourceException(Reason.INVALID_ADDRESS);
        return scheme(scheme) + "://" + host + path;
    }

    private String scheme(String typed) {
        if (this != WEBDAV) return schemes.get(0);
        return typed.startsWith("https") || typed.endsWith("davs") ? "https" : "http";
    }

    /** The host with a port only if it is an unusual one. */
    public String host(String address) {
        URI uri = URI.create(address);
        return uri.getPort() < 0 || uri.getPort() == port ? hostOf(address) : hostOf(address) + ":" + uri.getPort();
    }

    /** {@link URI#getHost} knows neither underscores nor umlauts. */
    private static String hostOf(String address) {
        String authority = address.substring(address.indexOf("://") + 3).split("/", 2)[0];
        return authority.replaceFirst(":\\d+$", "");
    }

    /** Blocks no longer than it takes to look at the address. */
    public Source open(String address, Login login, Web web, ShareSource.Browser browser)
            throws SourceException {
        return switch (this) {
            case SMB, SFTP, NFS -> new ShareSource(browser, address, login);
            case FTP, FTPS -> ftp(address, login);
            case WEBDAV -> new WebDavSource(web, address, login);
        };
    }

    private Source ftp(String address, Login login) {
        String authority = address.substring(address.indexOf("://") + 3).split("/", 2)[0];
        var number = java.util.regex.Pattern.compile(":(\\d+)$").matcher(authority);
        int used = number.find() ? Integer.parseInt(number.group(1)) : port;
        String host = hostOf(address).replaceAll("[\\[\\]]", "");
        String rest = address.substring(address.indexOf(authority) + authority.length());
        return new FtpSource(host, used, this == FTPS, rest, login);
    }
}
