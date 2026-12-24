package dev.kadr.sources;

import java.util.List;

/**
 * How to play an entry now.
 *
 * @param address the engine can open by itself, or empty if it has to go through the content; it
 *     never contains a login
 * @param login the engine needs for the address
 * @param content for playing through a {@link Relay} and for downloads, or null
 * @param name of the file, such as film.mkv
 */
public record Location(
        String address, Login login, Content content, String name, List<Location> subtitles) {
    static Location content(Content content, String name) {
        return new Location("", Login.NONE, content, name, List.of());
    }

    Location with(List<Location> subtitles) {
        return new Location(address, login, content, name, subtitles);
    }

    @Override
    public String toString() {
        return "Location";
    }
}
