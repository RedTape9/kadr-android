package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Task;
import dev.kadr.iptv.XmlReader;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.*;

/** Folders of a WebDAV server, such as Nextcloud or a NAS. */
public final class WebDavSource extends FolderSource {
    private static final int MOST = 50_000;
    private static final String QUESTION =
            "<?xml version=\"1.0\" encoding=\"utf-8\"?><propfind xmlns=\"DAV:\"><prop>"
                    + "<resourcetype/><getcontentlength/></prop></propfind>";
    private final Web web;
    private final String origin;
    private final String base;
    private final Map<String, String> login;

    /**
     * @param address of the topmost folder
     */
    public WebDavSource(Web web, String address, Login login) throws SourceException {
        this.web = web;
        URL url = Web.url(address);
        String path = url.getPath().isEmpty() ? "/" : url.getPath();
        base = path.endsWith("/") ? path : path + "/";
        origin = url.getProtocol() + "://" + url.getAuthority();
        this.login = login.empty() ? Map.of() : Map.of("Authorization", basic(login));
    }

    static String basic(Login login) {
        String text = login.user() + ":" + login.password();
        return "Basic " + Base64.getEncoder().encodeToString(text.getBytes(UTF_8));
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.DOWNLOAD);
    }

    List<Entry> read(String folder, Task task) throws SourceException {
        Map<String, String> headers = new HashMap<>(login);
        headers.put("Depth", "1");
        headers.put("Content-Type", "application/xml; charset=utf-8");
        try (Web.Reply reply = web.send("PROPFIND", address(folder), headers, QUESTION, task)) {
            if (reply.status() != 207) throw new SourceException(Reason.WRONG_FORMAT);
            return parse(Web.limited(reply.body(), Web.LISTING), folder);
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    private String address(String id) {
        return origin + base + id;
    }

    private List<Entry> parse(InputStream in, String folder) throws IOException {
        List<Entry> result = new ArrayList<>();
        XmlReader xml = new XmlReader(in);
        String href = "", size = "", text = "";
        boolean collection = false, complete = false;
        for (var event = xml.next(); event != XmlReader.Event.EOF; event = xml.next()) {
            String name = xml.name().substring(xml.name().indexOf(':') + 1);
            switch (event) {
                case START -> {
                    text = "";
                    if (name.equals("response")) {
                        href = size = "";
                        collection = false;
                    }
                    collection |= name.equals("collection");
                }
                case TEXT -> text += xml.text();
                case END -> {
                    if (name.equals("href") && href.isEmpty()) href = text.trim();
                    if (name.equals("getcontentlength")) size = text.trim();
                    if (name.equals("response")) add(result, folder, href, collection, size);
                    complete |= name.equals("multistatus");
                    text = "";
                }
                default -> {}
            }
            if (result.size() > MOST) throw new SourceException(Reason.TOO_LARGE);
        }
        if (!complete) throw new SourceException(Reason.WRONG_FORMAT);
        return result;
    }

    /** Leaves out the folder itself and whatever a server claims to be elsewhere. */
    private void add(List<Entry> result, String folder, String href, boolean collection, String size) {
        String path = href.replaceFirst("(?i)^https?://[^/]*", "").split("[?#]", 2)[0];
        // Servers disagree on which signs to encode.
        path = Paths.encodePath(Paths.decode(path));
        String parent = Paths.encodePath(Paths.decode(base + folder));
        if (!path.startsWith(parent)) return;
        String name = path.substring(parent.length());
        if (name.endsWith("/")) name = name.substring(0, name.length() - 1);
        if (name.isEmpty() || name.contains("/") || Paths.climbs(name)) return;
        String title = Paths.decode(name);
        if (title.startsWith(".")) return;
        result.add(
                new Entry(
                        folder + name + (collection ? "/" : ""),
                        title,
                        collection ? Entry.Kind.FOLDER : Files.kind(title),
                        size.matches("\\d{1,18}") ? Long.parseLong(size) : 0));
    }

    Location file(String id) {
        return Location.content(
                new WebContent(web, address(id), login), Paths.decode(Paths.name(id)));
    }
}
