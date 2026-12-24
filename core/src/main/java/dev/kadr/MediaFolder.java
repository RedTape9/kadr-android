package dev.kadr;

/**
 * A folder whose videos belong to the library.
 *
 * @param available false if it could not be read last time, such as on a removed memory card
 */
public record MediaFolder(String uri, String name, boolean available) {}
