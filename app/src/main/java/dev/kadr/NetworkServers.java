package dev.kadr;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import dev.kadr.sources.*;

import java.util.*;

/** Saved servers; logins only exist in the {@link SecretStore}. All methods block. */
final class NetworkServers {
    /** Identifiers must fit into addresses and never be given out twice. */
    private static final long IDS = 1L << 48;

    private final SQLiteDatabase db;
    private final SecretStore secrets;

    NetworkServers(SQLiteDatabase db, SecretStore secrets) {
        this.db = db;
        this.secrets = secrets;
    }

    List<Server> list() {
        List<Server> result = new ArrayList<>();
        try (Cursor c =
                db.rawQuery(
                        "SELECT id, kind, name, address FROM servers"
                                + " ORDER BY name COLLATE NOCASE, id",
                        null)) {
            while (c.moveToNext()) {
                ServerKind kind = kind(c.getString(1));
                if (kind != null)
                    result.add(new Server(c.getLong(0), kind, c.getString(2), c.getString(3)));
            }
        }
        return result;
    }

    /** Null for one that a newer version of the app has added. */
    static ServerKind kind(String name) {
        for (ServerKind kind : ServerKind.values()) if (kind.name().equals(name)) return kind;
        return null;
    }

    /** Null if there is none. */
    Server find(long id) {
        for (Server server : list()) if (server.id() == id) return server;
        return null;
    }

    static long newId() {
        return 1 + (long) (Math.random() * IDS);
    }

    /**
     * Adds the server or replaces the one with the same id.
     *
     * @throws IllegalStateException if the login cannot be protected; nothing is stored then
     */
    void save(Server server, Login login) {
        if (login.empty()) secrets.remove(secret(server.id()));
        else secrets.put(secret(server.id()), login.user() + "\n" + login.password());
        db.insertWithOnConflict(
                "servers", null, values(server), SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static ContentValues values(Server server) {
        ContentValues values = new ContentValues();
        values.put("id", server.id());
        values.put("kind", server.kind().name());
        values.put("name", server.name());
        values.put("address", server.address());
        return values;
    }

    Login login(long id) {
        String secret = secrets.get(secret(id));
        if (secret == null) return Login.NONE;
        String[] parts = secret.split("\n", 2);
        return new Login(parts[0], parts.length < 2 ? "" : parts[1]);
    }

    /** Whether there is a login that cannot be decrypted any more. */
    boolean unreadable(long id) {
        return secrets.contains(secret(id)) && secrets.get(secret(id)) == null;
    }

    void remove(long id) {
        db.delete("servers", "id = ?", new String[] {String.valueOf(id)});
        secrets.remove(secret(id));
    }

    private static String secret(long id) {
        return "server." + id;
    }
}
