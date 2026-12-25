package dev.kadr;

import dev.kadr.sources.*;

/**
 * What was typed to add or change a server.
 *
 * @param id of the server to change, or 0 for a new one
 */
record ServerDraft(long id, ServerKind kind, String name, String address, Login login) {
    ServerDraft(ServerKind kind, String name, String address, Login login) {
        this(0, kind, name, address, login);
    }
}
