package dev.kadr;

import java.util.*;
import java.util.stream.Collectors;

/** Videos with history, favorites, bookmarks and choices, and the folders they come from. */
public final class LibraryBackup implements BackupPart {
    private final Library library;
    private final MediaFiles files;
    private final Remembered remembered;

    public LibraryBackup(Library library, MediaFiles files, Remembered remembered) {
        this.library = library;
        this.files = files;
        this.remembered = remembered;
    }

    /** Only what the app itself would add; other addresses in a file are ignored. */
    static boolean allowed(String uri) {
        return uri.length() <= 8192 && (uri.startsWith("content://")
                        || Links.playable(uri)
                        || Protocols.server(uri));
    }

    public String name() {
        return "library";
    }

    public Object save() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("videos", videos(false));
        List<Object> folders = new ArrayList<>();
        for (MediaFolder folder : files.folders()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("uri", folder.uri());
            entry.put("name", folder.name());
            folders.add(entry);
        }
        result.put("folders", folders);
        return result;
    }

    public Object saveSecrets() {
        List<Object> videos = videos(true);
        return videos.isEmpty() ? null : videos;
    }

    /** The least recent first, as the library loads them. */
    private List<Object> videos(boolean confidential) {
        List<Video> videos = library.list("", false);
        Collections.reverse(videos);
        return videos.stream()
                .filter(video -> Links.confidential(video.uri()) == confidential)
                .map(this::write)
                .collect(Collectors.toList());
    }

    /** Leaves out what is empty; most entries have little to tell. */
    private Object write(Video video) {
        MediaFile file = files.get(video.uri());
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("uri", video.uri());
        entry.put("title", video.title());
        put(entry, "position", video.position());
        put(entry, "duration", video.duration());
        if (video.favorite()) entry.put("favorite", true);
        if (!video.marks().isEmpty()) entry.put("marks", video.marks());
        put(entry, "added", file.added());
        if (file.watched()) entry.put("watched", true);
        put(entry, "width", file.width());
        put(entry, "height", file.height());
        if (!file.folder().isEmpty()) entry.put("folder", file.folder());
        if (!file.path().isEmpty()) entry.put("path", file.path());
        VideoChoices choices = remembered.get(video.uri());
        if (!choices.equals(VideoChoices.NONE)) entry.put("choices", write(choices));
        return entry;
    }

    private static void put(Map<String, Object> entry, String key, long value) {
        if (value != 0) entry.put(key, value);
    }

    private static Object write(VideoChoices choices) {
        Map<String, Object> entry = new LinkedHashMap<>();
        if (choices.audio() != null) entry.put("audio", choices.audio());
        if (choices.subtitle() != null) entry.put("subtitle", choices.subtitle());
        put(entry, "audioDelay", choices.audioDelay());
        put(entry, "subtitleDelay", choices.subtitleDelay());
        if (choices.scale() != null) entry.put("scale", choices.scale().name());
        if (choices.speed() != null) entry.put("speed", choices.speed());
        return entry;
    }

    private static List<Map<?, ?>> entries(Object data, Object secrets) {
        List<Map<?, ?>> result = new ArrayList<>();
        for (Object list : new Object[] {Json.map(data).get("videos"), secrets})
            for (Object entry : Json.list(list))
                if (allowed(Json.string(Json.map(entry).get("uri")))) result.add(Json.map(entry));
        return result;
    }

    public int count(Object data, Object secrets) {
        return entries(data, secrets).size();
    }

    public void restore(Object data, Object secrets, boolean replace) {
        if (replace) {
            files.clear();
            library.clear();
            remembered.forgetAll();
        }
        List<MediaFolder> folders = new ArrayList<>();
        for (Object entry : Json.list(Json.map(data).get("folders"))) {
            String uri = Json.string(Json.map(entry).get("uri"));
            if (uri.length() <= 8192 && uri.startsWith("content://"))
                folders.add(new MediaFolder(uri, text(Json.map(entry).get("name")), true));
        }
        List<Video> videos = new ArrayList<>();
        Map<String, MediaFile> known = new HashMap<>();
        for (Map<?, ?> entry : entries(data, secrets)) {
            Video video = video(entry);
            videos.add(video);
            known.put(video.uri(), file(entry));
        }
        library.restore(videos);
        files.restore(folders, known);
        for (Map<?, ?> entry : entries(data, secrets)) {
            String uri = Json.string(entry.get("uri"));
            if (entry.get("choices") instanceof Map<?, ?> choices
                    && remembered.get(uri).equals(VideoChoices.NONE))
                remembered.put(uri, choices(choices));
        }
    }

    private static Video video(Map<?, ?> entry) {
        List<Long> marks =
                Json.list(entry.get("marks")).stream()
                        .map(Json::number)
                        .filter(time -> time >= 0)
                        .distinct()
                        .sorted()
                        .limit(10_000)
                        .collect(Collectors.toList());
        return new Video(
                Json.string(entry.get("uri")),
                text(entry.get("title")),
                Math.max(0, Json.number(entry.get("position"))),
                Math.max(0, Json.number(entry.get("duration"))),
                Json.flag(entry.get("favorite")),
                marks,
                0);
    }

    private static MediaFile file(Map<?, ?> entry) {
        return new MediaFile(
                Math.max(0, Json.number(entry.get("added"))),
                Json.string(entry.get("folder")),
                text(entry.get("path")),
                size(entry.get("width")),
                size(entry.get("height")),
                false,
                Json.flag(entry.get("watched")));
    }

    private static int size(Object value) {
        return (int) Math.max(MediaFile.UNREADABLE, Math.min(100_000, Json.number(value)));
    }

    private static String text(Object value) {
        String text = Json.string(value);
        return text.length() > 1000 ? text.substring(0, 1000) : text;
    }

    private static VideoChoices choices(Map<?, ?> entry) {
        Aspect scale = null;
        for (Aspect each : Aspect.values()) if (each.name().equals(entry.get("scale"))) scale = each;
        return new VideoChoices(
                entry.get("audio") instanceof Long id ? Integer.valueOf(id.intValue()) : null,
                entry.get("subtitle") instanceof Long id ? Integer.valueOf(id.intValue()) : null,
                Json.number(entry.get("audioDelay")),
                Json.number(entry.get("subtitleDelay")),
                scale,
                entry.get("speed") instanceof Number speed
                        ? Float.valueOf(Playback.speed(speed.floatValue()))
                        : null);
    }
}
