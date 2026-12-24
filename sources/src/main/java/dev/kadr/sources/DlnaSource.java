package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Task;
import dev.kadr.iptv.XmlReader;
import dev.kadr.sources.SourceException.Reason;

import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Videos of a DLNA/UPnP media server. */
public final class DlnaSource implements Source {
    /** Finds a device again after its address has changed. */
    interface Finder {
        /** Null if it does not answer. */
        String find(String id, Task task) throws SourceException;
    }

    private static final int PAGE = 200;
    private static final int MOST = 20_000;
    private static final Pattern RESULT =
            Pattern.compile("<(?:\\w+:)?Result[^>]*>(.*)</(?:\\w+:)?Result>", Pattern.DOTALL);
    private static final Pattern RETURNED =
            Pattern.compile("<(?:\\w+:)?NumberReturned[^>]*>\\s*(\\d{1,9})");
    private static final Pattern ERROR = Pattern.compile("<(?:\\w+:)?errorCode[^>]*>\\s*(\\d{1,4})");
    private static final Pattern DURATION = Pattern.compile("(\\d{1,4}):(\\d{1,2}):(\\d{1,2})(\\.\\d+)?.*");

    /**
     * One of the ways to get an item.
     *
     * @param converted whether the server creates it on the fly
     */
    private record Resource(String address, String type, long size, long duration, boolean converted) {}

    private record Item(
            String id, String title, boolean folder, boolean video, String image, List<Resource> resources) {}

    private final Web web;
    private final String address;
    private final Finder finder;
    private volatile DlnaDevice device;

    /**
     * @param address of the description, with the id of the device behind a #
     */
    DlnaSource(Web web, String address, Finder finder) {
        this.web = web;
        this.address = address;
        this.finder = finder;
    }

    public DlnaSource(Web web, String address) {
        this(web, address, DlnaSource::search);
    }

    private static String search(String id, Task task) throws SourceException {
        String[] result = new String[1];
        Ssdp.search(id, 3000, found -> result[0] = found, task);
        return result[0];
    }

    public Set<Capability> capabilities() {
        return EnumSet.of(Capability.DOWNLOAD, Capability.IMAGES);
    }

    private DlnaDevice device(Task task) throws SourceException {
        DlnaDevice known = device;
        if (known != null) return known;
        String[] parts = address.split("#", 2);
        String id = parts.length < 2 ? "" : parts[1];
        try {
            known = DlnaDevice.describe(web, parts[0], task);
            if (!id.isEmpty() && !known.id().equals(id)) known = null;
        } catch (SourceException failure) {
            if (id.isEmpty() || failure.reason() == Reason.CANCELLED) throw failure;
        }
        if (known == null) {
            String moved = finder.find(id, task);
            if (moved == null) throw new SourceException(Reason.UNREACHABLE);
            known = DlnaDevice.describe(web, moved, task);
        }
        return device = known;
    }

    public List<Entry> list(String folder, Task task) throws SourceException {
        List<Entry> result = new ArrayList<>();
        // Not every server knows how many there are.
        for (int start = 0; start < MOST; ) {
            Page page = browse(folder, "BrowseDirectChildren", start, task);
            for (Item item : page.items) result.add(entry(item));
            start += page.count;
            if (page.count < PAGE) break;
        }
        result.sort(Comparator.comparing(entry -> !entry.folder()));
        return result;
    }

    private static Entry entry(Item item) {
        Resource best = best(item);
        Entry.Kind kind =
                item.folder ? Entry.Kind.FOLDER : best == null ? Entry.Kind.OTHER : Entry.Kind.VIDEO;
        return new Entry(
                item.id,
                item.title,
                kind,
                best == null ? 0 : best.size,
                best == null ? 0 : best.duration,
                null,
                item.image);
    }

    /** The original rather than something the server has to convert. */
    private static Resource best(Item item) {
        if (item.folder) return null;
        for (boolean converted : new boolean[] {false, true})
            for (Resource each : item.resources)
                if (each.converted == converted
                        && (each.type.startsWith("video/")
                                || item.video && each.type.startsWith("application/"))) return each;
        return null;
    }

    public Location locate(String id, Task task) throws SourceException {
        List<Item> items = browse(id, "BrowseMetadata", 0, task).items;
        Resource best = items.isEmpty() ? null : best(items.get(0));
        if (best == null) throw new SourceException(Reason.NOT_FOUND);
        List<Location> subtitles = new ArrayList<>();
        for (Resource each : items.get(0).resources)
            if (subtitle(each)) subtitles.add(location(each, items.get(0).title));
        return location(best, items.get(0).title).with(subtitles);
    }

    private static boolean subtitle(Resource resource) {
        return resource.type.startsWith("text/")
                || resource.type.equals("application/x-subrip")
                || Files.kind(resource.address.split("\\?")[0]) == Entry.Kind.SUBTITLE;
    }

    private Location location(Resource resource, String title) {
        String extension = Files.extension(resource.address.split("[?#]")[0]);
        if (!extension.matches("[a-z0-9]{2,5}")) extension = Files.extensionOf(resource.type);
        String name = Files.extension(title).equals(extension) ? title : title + "." + extension;
        return new Location(
                resource.address,
                Login.NONE,
                new WebContent(web, resource.address, Map.of()),
                name,
                List.of(),
                !resource.converted,
                null);
    }

    public Content image(String image) {
        return new WebContent(web, image, Map.of());
    }

    /**
     * @param count of everything the server has sent, usable or not
     */
    private record Page(List<Item> items, int count) {}

    private Page browse(String id, String flag, int start, Task task) throws SourceException {
        DlnaDevice target = device(task);
        String body =
                "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope"
                        + " xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
                        + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                        + "<u:Browse xmlns:u=\"" + escape(target.type()) + "\"><ObjectID>"
                        + escape(id.isEmpty() ? "0" : id) + "</ObjectID><BrowseFlag>" + flag
                        + "</BrowseFlag><Filter>*</Filter><StartingIndex>" + start
                        + "</StartingIndex><RequestedCount>" + (flag.endsWith("Metadata") ? 0 : PAGE)
                        + "</RequestedCount><SortCriteria></SortCriteria></u:Browse></s:Body></s:Envelope>";
        Map<String, String> headers =
                Map.of(
                        "Content-Type", "text/xml; charset=\"utf-8\"",
                        "SOAPACTION", "\"" + target.type() + "#Browse\"");
        String answer;
        try (Web.Reply reply = web.exchange("POST", target.control(), headers, body, task)) {
            answer = Web.text(reply.body(), Web.LISTING);
            Matcher error = ERROR.matcher(answer);
            if (reply.status() == 500 && error.find())
                throw new SourceException(
                        error.group(1).equals("701") || error.group(1).equals("710")
                                ? Reason.NOT_FOUND
                                : Reason.SERVER_ERROR);
            if (reply.status() != 200) throw SourceException.status(reply.status());
            Matcher result = RESULT.matcher(answer);
            if (!result.find()) throw new SourceException(Reason.WRONG_FORMAT);
            List<Item> items = items(unescape(result.group(1)));
            Matcher returned = RETURNED.matcher(answer);
            return new Page(items, returned.find() ? Integer.parseInt(returned.group(1)) : items.size());
        } catch (IOException | RuntimeException failure) {
            // The device may have got another address meanwhile.
            device = null;
            throw SourceException.of(failure, task);
        }
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /** The answer holds a second document as text. */
    private static String unescape(String text) {
        String trimmed = text.trim();
        if (trimmed.startsWith("<![CDATA[")) return trimmed.substring(9, trimmed.length() - 3);
        return trimmed.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replaceAll("&#(?:39|x27);", "'")
                .replaceAll("&#(?:34|x22);", "\"")
                .replace("&amp;", "&");
    }

    private static List<Item> items(String didl) throws IOException {
        List<Item> result = new ArrayList<>();
        XmlReader xml = new XmlReader(new ByteArrayInputStream(didl.getBytes(UTF_8)));
        String id = "", title = "", kind = "", image = "", text = "";
        Resource open = null;
        List<Resource> resources = new ArrayList<>();
        for (var event = xml.next(); event != XmlReader.Event.EOF; event = xml.next()) {
            String name = xml.name().substring(xml.name().indexOf(':') + 1);
            if (event == XmlReader.Event.TEXT) text += xml.text();
            else if (event == XmlReader.Event.START) {
                text = "";
                if (name.equals("item") || name.equals("container")) {
                    id = xml.attribute("id");
                    title = kind = image = "";
                    resources = new ArrayList<>();
                }
                if (name.equals("res")) open = resource(xml);
                if (name.startsWith("CaptionInfo")) open = new Resource("", "text/srt", 0, 0, false);
            } else {
                String value = text.trim();
                text = "";
                switch (name) {
                    case "title" -> title = value;
                    case "class" -> kind = value;
                    case "albumArtURI" -> image = image.isEmpty() && web(value) ? value : image;
                    case "res", "CaptionInfoEx", "CaptionInfo" -> {
                        if (open != null && web(value))
                            resources.add(
                                    new Resource(value, open.type, open.size, open.duration, open.converted));
                        open = null;
                    }
                    case "item", "container" -> {
                        if (id.isEmpty()) break;
                        boolean video = kind.startsWith("object.item.videoItem");
                        boolean folder = name.equals("container");
                        result.add(new Item(id, title, folder, video, image, resources));
                    }
                    default -> {}
                }
            }
        }
        return result;
    }

    private static boolean web(String address) {
        try {
            Web.url(address);
            return true;
        } catch (SourceException other) {
            return false;
        }
    }

    /** Null if it cannot be fetched by HTTP or is encrypted for certain devices. */
    private static Resource resource(XmlReader xml) {
        String[] protocol = xml.attribute("protocolInfo").split(":", 4);
        if (protocol.length < 3 || !protocol[0].equals("http-get")) return null;
        String type = protocol[2].toLowerCase(Locale.ROOT);
        if (type.contains("dtcp")) return null;
        String size = xml.attribute("size");
        return new Resource(
                "",
                type,
                size.matches("\\d{1,18}") ? Long.parseLong(size) : 0,
                duration(xml.attribute("duration")),
                protocol.length > 3 && protocol[3].contains("DLNA.ORG_CI=1"));
    }

    private static long duration(String text) {
        Matcher parts = DURATION.matcher(text);
        if (!parts.matches()) return 0;
        long seconds =
                Long.parseLong(parts.group(1)) * 3600
                        + Long.parseLong(parts.group(2)) * 60
                        + Long.parseLong(parts.group(3));
        return seconds * 1000;
    }
}
