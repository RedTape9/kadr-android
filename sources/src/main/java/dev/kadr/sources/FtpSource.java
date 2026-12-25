package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.io.IOException;
import java.util.*;
import java.util.regex.*;

/** Folders of an FTP server, on request with TLS. */
public final class FtpSource extends FolderSource {
    // type=file;size=12;modify=2024; film.mkv
    private static final Pattern PRECISE = Pattern.compile("([^ ]*) (.+)");
    // drwxr-xr-x 2 user group 4096 Jan 01 2024 films
    private static final Pattern UNIX =
            Pattern.compile("([-dl])\\S{9,}\\s+\\d+\\s+\\S+\\s+\\S+\\s+(\\d+)\\s+\\S+\\s+\\S+\\s+\\S+ (.+)");
    // 01-31-24  08:15PM  <DIR>  films
    private static final Pattern WINDOWS =
            Pattern.compile("\\d\\d-\\d\\d-\\d{2,4}\\s+\\S+\\s+(<DIR>|\\d+)\\s+(.+)");
    private final String host;
    private final int port;
    private final boolean secure;
    private final String base;
    private final Login login;

    /**
     * @param base encoded path of the topmost folder, or empty for the one the server chooses
     */
    public FtpSource(String host, int port, boolean secure, String base, Login login) {
        this.host = host;
        this.port = port;
        this.secure = secure;
        String path = Paths.decode(base);
        this.base = path.isEmpty() || path.endsWith("/") ? path : path + "/";
        this.login = login;
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.DOWNLOAD);
    }

    private String path(String id) {
        return base + Paths.decode(id);
    }

    private FtpClient connect(Task task) throws SourceException {
        return new FtpClient(host, port, secure, login, task);
    }

    List<Entry> read(String folder, Task task) throws SourceException {
        try (FtpClient client = connect(task)) {
            String path = path(folder);
            FtpClient.Listing listing = client.list(path.isEmpty() ? "." : path);
            List<Entry> result = new ArrayList<>();
            for (String line : listing.text().split("\\r?\\n")) {
                Entry entry = listing.precise() ? precise(folder, line) : classic(folder, line);
                if (entry != null) result.add(entry);
            }
            return result;
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    private static Entry precise(String folder, String line) {
        Matcher parts = PRECISE.matcher(line);
        if (!parts.matches()) return null;
        String type = "", size = "0";
        for (String fact : parts.group(1).toLowerCase(Locale.ROOT).split(";")) {
            if (fact.startsWith("type=")) type = fact.substring(5);
            if (fact.startsWith("size=")) size = fact.substring(5);
        }
        if (!type.equals("dir") && !type.equals("file")) return null;
        return entry(folder, parts.group(2), type.equals("dir"), size);
    }

    static Entry classic(String folder, String line) {
        Matcher unix = UNIX.matcher(line);
        // Where a link leads is unknown until it is opened, so it counts by its name.
        if (unix.matches())
            return unix.group(1).equals("l")
                    ? link(folder, unix.group(3).split(" -> ", 2)[0])
                    : entry(folder, unix.group(3), unix.group(1).equals("d"), unix.group(2));
        Matcher windows = WINDOWS.matcher(line);
        if (!windows.matches()) return null;
        boolean directory = windows.group(1).equals("<DIR>");
        return entry(folder, windows.group(2), directory, directory ? "0" : windows.group(1));
    }

    private static Entry link(String folder, String name) {
        return entry(folder, name, Files.kind(name) == Entry.Kind.OTHER, "0");
    }

    private static Entry entry(String folder, String name, boolean directory, String size) {
        if (name.startsWith(".") || name.contains("/")) return null;
        return new Entry(
                folder + Paths.encode(name) + (directory ? "/" : ""),
                name,
                directory ? Entry.Kind.FOLDER : Files.kind(name),
                size.matches("\\d{1,18}") ? Long.parseLong(size) : 0);
    }

    Location file(String id) {
        return Location.content((from, task) -> open(path(id), from, task), Paths.decode(Paths.name(id)));
    }

    private Content.Part open(String path, long from, Task task) throws SourceException {
        FtpClient client = connect(task);
        try {
            long size = client.size(path);
            String version = client.version(path);
            boolean beyond = size >= 0 && from >= size;
            boolean restarted = from > 0 && !beyond && client.restart(from);
            long start = restarted ? from : 0;
            long left = size < 0 ? -1 : size - start;
            return new Content.Part(
                    new Web.Body(client.read(path), left, client::close, task), start, size, "", version);
        } catch (IOException | RuntimeException failure) {
            client.close();
            throw SourceException.of(failure, task);
        }
    }
}
