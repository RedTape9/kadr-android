package dev.kadr;

import java.util.List;

/**
 * A row of films or series: either what the library knows, or a part of the catalogue of the TV
 * sources that is only read when the row is seen.
 *
 * @param key tells it apart from the others, also after the screen was built again
 * @param titles of the library, or null
 * @param filter what to read, or null
 * @param wide shows pictures of videos instead of posters
 */
record FilmShelf(
        String key, String name, List<Titles.Title> titles, IptvFilter filter, boolean wide) {
    static FilmShelf library(String key, String name, List<Titles.Title> titles) {
        return new FilmShelf(key, name, titles, null, false);
    }

    static FilmShelf started(String name, List<Titles.Title> titles) {
        return new FilmShelf("started", name, titles, null, true);
    }

    static FilmShelf catalogue(String key, String name, IptvFilter filter) {
        return new FilmShelf(key, name, null, filter, false);
    }
}
