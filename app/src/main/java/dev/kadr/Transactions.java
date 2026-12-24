package dev.kadr;

import android.database.sqlite.SQLiteDatabase;

/** Short transactions, between which other writers get their turn. */
final class Transactions {
    private Transactions() {}

    static void run(SQLiteDatabase db, Runnable change) {
        // Not exclusive: readers continue with the previous state.
        db.beginTransactionNonExclusive();
        try {
            change.run();
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Repeats a statement that is limited to some rows until it finds no more. */
    static void drain(SQLiteDatabase db, String delete, Object... arguments) {
        int[] changed = new int[1];
        do {
            run(
                    db,
                    () -> {
                        try (var statement = db.compileStatement(delete)) {
                            for (int i = 0; i < arguments.length; i++)
                                statement.bindString(i + 1, arguments[i].toString());
                            changed[0] = statement.executeUpdateDelete();
                        }
                    });
        } while (changed[0] > 0);
    }
}
