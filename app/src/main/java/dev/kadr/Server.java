package dev.kadr;

import dev.kadr.sources.ServerKind;

/**
 * A saved server or share. Its login is kept apart, see {@link NetworkServers}.
 *
 * @param id never used again after the server has been removed
 * @param address complete, without a login
 */
record Server(long id, ServerKind kind, String name, String address) {}
