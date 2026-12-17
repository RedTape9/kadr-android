package dev.kadr;

import android.app.Application;

import java.util.*;

public final class Kadr extends Application {
    Library library;
    // Keep arbitrarily large queues out of Binder transactions.
    List<String> queue = Collections.emptyList();

    public void onCreate() {
        super.onCreate();
        library = new Library(new VideoStore(this));
    }
}
