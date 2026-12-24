package dev.kadr;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;

final class Startup {
    /** Waits until the saved library has been read in the background. */
    static void finish(Application app) {
        Library library = ((Kadr) app).library;
        long until = System.nanoTime() + 30_000_000_000L;
        while (!library.ready()) {
            assertTrue("Library was not loaded", System.nanoTime() < until);
            shadowOf(Looper.getMainLooper()).idle();
            Thread.yield();
        }
    }
}
