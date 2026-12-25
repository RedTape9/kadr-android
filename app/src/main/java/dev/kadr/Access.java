package dev.kadr;

import dev.kadr.sources.Login;

import java.util.List;

/**
 * What an engine needs to open media besides the address.
 *
 * @param subtitles addresses that need the same login, the best one first
 */
record Access(Login login, List<String> subtitles) {
    static final Access NONE = new Access(Login.NONE, List.of());
}
