package dev.kadr.sources;

import java.util.List;
import java.util.Map;

/**
 * How to play an entry now.
 *
 * @param address the engine can open by itself, or empty if it has to go through the content; it
 *     never contains a login
 * @param login the engine needs for the address
 * @param content for playing through a {@link Relay} and for downloads, or null
 * @param name of the file, such as film.mkv
 * @param downloadable whether the server allows to keep a copy
 * @param progress what the server knows about watching it, or null
 */
public record Location(
        String address,
        Login login,
        Content content,
        String name,
        List<Location> subtitles,
        boolean downloadable,
        Entry.Progress progress) {
    /** A file on a web server, whose name comes from the address. */
    public static Location file(Web web, String address, Map<String, String> headers) {
        String name = Paths.decode(Paths.name(address.split("[?#]")[0]));
        return content(new WebContent(web, address, headers), name);
    }

    static Location content(Content content, String name) {
        return new Location("", Login.NONE, content, name, List.of(), true, null);
    }

    Location with(List<Location> subtitles) {
        return new Location(address, login, content, name, subtitles, downloadable, progress);
    }

    Location with(Entry.Progress progress) {
        return new Location(address, login, content, name, subtitles, downloadable, progress);
    }

    @Override
    public String toString() {
        return "Location";
    }
}
