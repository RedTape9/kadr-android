package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

import java.util.*;

/** Programme guides in the order of their priority. */
final class IptvGuides {
    private IptvGuides() {}

    /** Takes over the guides a source names, keeping the user's settings for known ones. */
    static void sync(SQLiteDatabase db, long source, Collection<String> addresses) {}
}
