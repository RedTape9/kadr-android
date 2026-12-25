package dev.kadr.sources;

import dev.kadr.iptv.Json;
import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.util.*;

/** Libraries of a Jellyfin or Emby server, which share their interface. */
public final class MediaServerSource implements Source {
    private static final int PAGE = 500;
    private static final int MOST = 20_000;
    private static final long TICKS = 10_000;
    private static final Set<String> OTHER_LIBRARIES =
            Set.of("music", "books", "photos", "livetv", "playlists");
    private final Web web;
    private final String address;
    private final String user;
    private final Map<String, String> headers;

    /**
     * @param login of {@link #signIn}
     */
    public MediaServerSource(Web web, String address, Login login) {
        this.web = web;
        this.address = address;
        user = login.user();
        headers = headers(login.password(), "");
    }

    /** Jellyfin reads the first header, Emby the others. */
    private static Map<String, String> headers(String token, String device) {
        String client = "MediaBrowser Client=\"Kadr\", Device=\"Android\", Version=\"1\"";
        if (!device.isEmpty()) client += ", DeviceId=\"" + device + "\"";
        Map<String, String> result = new HashMap<>();
        result.put("Accept", "application/json");
        result.put("X-Emby-Authorization", client);
        if (!token.isEmpty()) {
            client += ", Token=\"" + token + "\"";
            result.put("X-Emby-Token", token);
        }
        result.put("Authorization", client);
        return result;
    }

    /**
     * Exchanges a password for a token.
     *
     * @return the id of the user and the token
     */
    static Login signIn(Web web, String address, Login login, Task task) throws SourceException {
        Map<String, String> sent = headers("", UUID.randomUUID().toString());
        sent.put("Content-Type", "application/json");
        String body =
                "{\"Username\":" + quote(login.user()) + ",\"Pw\":" + quote(login.password()) + "}";
        try (Web.Reply reply =
                web.send("POST", address + "/Users/AuthenticateByName", sent, body, task)) {
            Object answer = Json.read(Web.limited(reply.body(), Web.LISTING));
            String token = text(answer, "AccessToken");
            String id = Json.text(Json.object(answer, "User"), "Id");
            if (token.isEmpty() || !id.matches("[\\w-]+")) throw new SourceException(Reason.WRONG_FORMAT);
            return new Login(id, token);
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    static String quote(String text) {
        StringBuilder result = new StringBuilder("\"");
        for (char c : text.toCharArray())
            if (c < ' ') result.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            else result.append(c == '"' || c == '\\' ? "\\" : "").append(c);
        return result.append('"').toString();
    }

    @SuppressWarnings("unchecked")
    private static String text(Object object, String name) {
        return object instanceof Map<?, ?> map ? Json.text((Map<String, Object>) map, name) : "";
    }

    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    private Object get(String path, Task task) throws SourceException {
        try (Web.Reply reply = web.send("GET", address + path, headers, null, task)) {
            return Json.read(Web.limited(reply.body(), Web.LISTING));
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    private void post(String path, String body, Task task) throws SourceException {
        Map<String, String> sent = new HashMap<>(headers);
        sent.put("Content-Type", "application/json");
        web.send("POST", address + path, sent, body, task).close();
    }

    private static String id(String id) throws SourceException {
        if (!id.matches("[\\w-]{1,64}")) throw new SourceException(Reason.NOT_FOUND);
        return id;
    }

    public List<Entry> list(String folder, Task task) throws SourceException {
        List<Entry> result = new ArrayList<>();
        if (folder.isEmpty()) {
            for (Map<String, Object> view : items(get("/Users/" + user + "/Views", task)))
                if (!OTHER_LIBRARIES.contains(Json.text(view, "CollectionType"))) add(result, view);
            return result;
        }
        for (int start = 0; start < MOST; start += PAGE) {
            String query =
                    "?ParentId=" + id(folder) + "&SortBy=IsFolder,SortName&SortOrder=Ascending"
                            + "&StartIndex=" + start + "&Limit=" + PAGE;
            List<Map<String, Object>> page = items(get("/Users/" + user + "/Items" + query, task));
            for (Map<String, Object> item : page) add(result, item);
            if (page.size() < PAGE) break;
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> items(Object answer) throws SourceException {
        if (!(answer instanceof Map<?, ?> map) || !(map.get("Items") instanceof List<?> items))
            throw new SourceException(Reason.WRONG_FORMAT);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : items) if (item instanceof Map<?, ?> each) result.add((Map<String, Object>) each);
        return result;
    }

    private static void add(List<Entry> result, Map<String, Object> item) {
        boolean folder = Json.text(item, "IsFolder").equals("true");
        // Episodes that are known but missing have no file.
        boolean video =
                Json.text(item, "MediaType").equals("Video")
                        && !Json.text(item, "LocationType").equals("Virtual");
        String id = Json.text(item, "Id");
        if (!folder && !video || !id.matches("[\\w-]{1,64}")) return;
        String tag = Json.text(Json.object(item, "ImageTags"), "Primary");
        result.add(
                new Entry(
                        id,
                        title(item),
                        folder ? Entry.Kind.FOLDER : Entry.Kind.VIDEO,
                        0,
                        folder ? 0 : Json.number(item, "RunTimeTicks") / TICKS,
                        progress(item),
                        tag.matches("\\w+") ? id : ""));
    }

    private static Entry.Progress progress(Map<String, Object> item) {
        Map<String, Object> seen = Json.object(item, "UserData");
        return new Entry.Progress(
                Json.number(seen, "PlaybackPositionTicks") / TICKS,
                Json.text(seen, "Played").equals("true"));
    }

    private static String title(Map<String, Object> item) {
        String name = Json.text(item, "Name");
        String number = Json.text(item, "IndexNumber"), year = Json.text(item, "ProductionYear");
        if (Json.text(item, "Type").equals("Episode") && !number.isEmpty()) return number + ". " + name;
        return Json.text(item, "Type").equals("Movie") && !year.isEmpty() ? name + " (" + year + ")" : name;
    }

    @SuppressWarnings("unchecked")
    public Location locate(String id, Task task) throws SourceException {
        Object item = get("/Users/" + user + "/Items/" + id(id), task);
        if (!(item instanceof Map<?, ?> found)) throw new SourceException(Reason.WRONG_FORMAT);
        for (Object each : Json.entries(found.get("MediaSources")))
            if (each instanceof Map<?, ?> source)
                return location(id, (Map<String, Object>) found, (Map<String, Object>) source);
        throw new SourceException(Reason.NOT_FOUND);
    }

    /** Asks for the file as it is, so that the server has nothing to convert. */
    private Location location(String id, Map<String, Object> item, Map<String, Object> source)
            throws SourceException {
        String version = id(Json.text(source, "Id"));
        String container = Json.text(source, "Container").split(",")[0];
        if (!container.matches("\\w{2,5}")) container = "mkv";
        String file = "/Videos/" + id + "/stream?static=true&mediaSourceId=" + version;
        List<Location> subtitles = new ArrayList<>();
        for (Object each : Json.entries(source.get("MediaStreams")))
            if (text(each, "Type").equals("Subtitle") && text(each, "IsExternal").equals("true")) {
                String index = text(each, "Index");
                String format = text(each, "Codec").replace("subrip", "srt");
                if (index.matches("\\d{1,4}") && format.matches("srt|ass|ssa|vtt"))
                    subtitles.add(
                            Location.content(
                                    content("/Videos/" + id + "/" + version + "/Subtitles/" + index
                                                    + "/0/Stream." + format),
                                    "subtitle." + format));
            }
        return new Location(
                "",
                Login.NONE,
                content(file),
                title(item) + "." + container,
                subtitles,
                !Json.text(item, "CanDownload").equals("false"),
                progress(item));
    }

    private Content content(String path) {
        return new WebContent(web, address + path, headers);
    }

    public Content image(String image) {
        return content("/Items/" + Paths.encode(image) + "/Images/Primary?maxHeight=240&quality=80");
    }

    public void report(String id, Entry.Progress progress, long duration, Task task)
            throws SourceException {
        post(
                "/Users/" + user + "/Items/" + id(id) + "/UserData",
                "{\"PlaybackPositionTicks\":" + progress.position() * TICKS
                        + ",\"Played\":" + progress.finished() + "}",
                task);
    }

    public void signOut(Task task) throws SourceException {
        post("/Sessions/Logout", "", task);
    }
}
