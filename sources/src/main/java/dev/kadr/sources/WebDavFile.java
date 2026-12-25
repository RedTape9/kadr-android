package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.io.IOException;
import java.util.*;

/** One small file on a WebDAV server that several devices write. */
public final class WebDavFile {
    private static final long LARGEST = 64 << 20;
    private final Web web;
    private final String address;
    private final Map<String, String> login;

    /**
     * @param version for {@link #write}, or empty if the server names none
     */
    public record Copy(String text, String version) {
        @Override
        public String toString() {
            return "Copy";
        }
    }

    /**
     * @param folder address of an existing folder
     */
    public WebDavFile(Web web, String folder, Login login, String name) throws SourceException {
        this.web = web;
        Web.url(folder);
        address = (folder.endsWith("/") ? folder : folder + "/") + Paths.encode(name);
        this.login =
                login.empty() ? Map.of() : Map.of("Authorization", WebDavSource.basic(login));
    }

    /** Null if there is no such file. */
    public Copy read(Task task) throws SourceException {
        try (Web.Reply reply = web.exchange("GET", address, login, null, task)) {
            if (reply.status() == 404) return null;
            if (reply.status() / 100 != 2) throw SourceException.status(reply.status());
            return new Copy(Web.text(reply.body(), LARGEST), reply.header("etag"));
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    /**
     * Replaces the file unless somebody else has changed it. Servers without versions cannot be
     * asked for that, so it is only compared shortly before.
     *
     * @param known what was read before, or null if there was no file
     * @return whether it was written
     */
    public boolean write(String text, Copy known, Task task) throws SourceException {
        Map<String, String> headers = new HashMap<>(login);
        headers.put("Content-Type", "application/json");
        boolean strong = known != null && known.version().startsWith("\"");
        if (known == null) headers.put("If-None-Match", "*");
        else if (strong) headers.put("If-Match", known.version());
        if (!strong) {
            Copy now = read(task);
            if (!Objects.equals(now == null ? null : now.text(), known == null ? null : known.text()))
                return false;
        }
        try (Web.Reply reply = web.exchange("PUT", address, headers, text, task)) {
            if (reply.status() == 412) return false;
            if (reply.status() / 100 != 2) throw SourceException.status(reply.status());
            return true;
        }
    }
}
