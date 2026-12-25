package dev.kadr.sources;

import dev.kadr.iptv.Json;
import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.util.*;

/** Films and series of a Plex media server. Ids of folders are paths, those of videos numbers. */
public final class PlexSource implements Source {
    private static final int PAGE = 500;
    private static final int MOST = 20_000;
    private static final String FOLDER = "/library/(sections/\\d+/all|metadata/\\d+/children)";
    private final Web web;
    private final String address;
    private final Map<String, String> headers;

    /**
     * @param login with an id of this installation instead of a user name, and the token
     */
    public PlexSource(Web web, String address, Login login) {
        this.web = web;
        this.address = address;
        headers = PlexAccount.headers(login.user(), login.password());
    }

    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    /** The only object of every answer. */
    private Map<String, Object> get(String path, Map<String, String> more, Task task)
            throws SourceException {
        Map<String, String> sent = new HashMap<>(headers);
        sent.putAll(more);
        try (Web.Reply reply = web.send("GET", address + path, sent, null, task)) {
            Object answer = Json.read(Web.limited(reply.body(), Web.LISTING));
            if (!(answer instanceof Map<?, ?> map) || !map.containsKey("MediaContainer"))
                throw new SourceException(Reason.WRONG_FORMAT);
            return Json.object(answer, "MediaContainer");
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> objects(Map<String, Object> parent, String name) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object each : Json.entries(parent.get(name)))
            if (each instanceof Map<?, ?> map) result.add((Map<String, Object>) map);
        return result;
    }

    public List<Entry> list(String folder, Task task) throws SourceException {
        List<Entry> result = new ArrayList<>();
        if (folder.isEmpty()) {
            for (Map<String, Object> section : objects(get("/library/sections", Map.of(), task), "Directory"))
                if (Json.text(section, "type").matches("movie|show") && Json.text(section, "key").matches("\\d+"))
                    result.add(
                            new Entry(
                                    "/library/sections/" + Json.text(section, "key") + "/all",
                                    Json.text(section, "title"),
                                    Entry.Kind.FOLDER,
                                    0));
            return result;
        }
        if (!folder.matches(FOLDER)) throw new SourceException(Reason.NOT_FOUND);
        for (int start = 0; start < MOST; start += PAGE) {
            Map<String, String> page =
                    Map.of(
                            "X-Plex-Container-Start", String.valueOf(start),
                            "X-Plex-Container-Size", String.valueOf(PAGE));
            List<Map<String, Object>> items = objects(get(folder, page, task), "Metadata");
            for (Map<String, Object> item : items) add(result, item);
            if (items.size() < PAGE) break;
        }
        return result;
    }

    private static void add(List<Entry> result, Map<String, Object> item) {
        String type = Json.text(item, "type"), key = Json.text(item, "ratingKey");
        boolean folder = type.equals("show") || type.equals("season");
        if (!key.matches("\\d+") || !folder && !type.matches("movie|episode|clip")) return;
        List<Map<String, Object>> parts = parts(item);
        result.add(
                new Entry(
                        folder ? "/library/metadata/" + key + "/children" : key,
                        title(item),
                        folder ? Entry.Kind.FOLDER : Entry.Kind.VIDEO,
                        parts.isEmpty() ? 0 : Json.number(parts.get(0), "size"),
                        folder ? 0 : Json.number(item, "duration"),
                        progress(item),
                        Json.text(item, "thumb").matches("/library/[\\w/-]+") ? Json.text(item, "thumb") : ""));
    }

    /** An offset exists only while something is left to watch. */
    private static Entry.Progress progress(Map<String, Object> item) {
        long offset = Json.number(item, "viewOffset");
        return new Entry.Progress(offset, offset == 0 && Json.number(item, "viewCount") > 0);
    }

    private static List<Map<String, Object>> parts(Map<String, Object> item) {
        List<Map<String, Object>> media = objects(item, "Media");
        return media.isEmpty() ? List.of() : objects(media.get(0), "Part");
    }

    private static String title(Map<String, Object> item) {
        String title = Json.text(item, "title"), year = Json.text(item, "year");
        if (Json.text(item, "type").equals("episode") && !Json.text(item, "index").isEmpty())
            return Json.text(item, "index") + ". " + title;
        return Json.text(item, "type").equals("movie") && !year.isEmpty() ? title + " (" + year + ")" : title;
    }

    public Location locate(String id, Task task) throws SourceException {
        List<Map<String, Object>> found =
                objects(get("/library/metadata/" + number(id), Map.of(), task), "Metadata");
        List<Map<String, Object>> parts = found.isEmpty() ? List.of() : parts(found.get(0));
        if (parts.isEmpty()) throw new SourceException(Reason.NOT_FOUND);
        Map<String, Object> part = parts.get(0);
        List<Location> subtitles = new ArrayList<>();
        for (Map<String, Object> stream : objects(part, "Stream")) {
            String key = Json.text(stream, "key"), format = Json.text(stream, "codec");
            if (Json.text(stream, "streamType").equals("3") && file(key) && format.matches("srt|ass|ssa|vtt"))
                subtitles.add(Location.content(content(key), "subtitle." + format));
        }
        if (!file(Json.text(part, "key"))) throw new SourceException(Reason.WRONG_FORMAT);
        String container = Json.text(part, "container");
        String name = title(found.get(0)) + "." + (container.matches("\\w{2,5}") ? container : "mkv");
        return Location.content(content(Json.text(part, "key")), name)
                .with(subtitles)
                .with(progress(found.get(0)));
    }

    private static boolean file(String path) {
        return path.matches("/library/[^\\s?#]+") && !Paths.climbs(path);
    }

    private static String number(String id) throws SourceException {
        if (!id.matches("\\d{1,18}")) throw new SourceException(Reason.NOT_FOUND);
        return id;
    }

    private Content content(String path) {
        return new WebContent(web, address + path, headers);
    }

    public Content image(String image) {
        return content(image);
    }

    public void report(String id, Entry.Progress progress, long duration, Task task)
            throws SourceException {
        String path =
                progress.finished()
                        ? "/:/scrobble?identifier=com.plexapp.plugins.library&key=" + number(id)
                        : "/:/timeline?state=stopped&ratingKey=" + number(id)
                                + "&key=%2Flibrary%2Fmetadata%2F" + id
                                + "&time=" + progress.position() + "&duration=" + duration;
        web.send("GET", address + path, headers, null, task).close();
    }
}
