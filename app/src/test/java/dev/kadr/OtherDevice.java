package dev.kadr;

import android.content.Context;
import android.content.ContextWrapper;

import java.io.File;

/** Has a database of its own, so that a test can have two devices. */
final class OtherDevice extends ContextWrapper {
    OtherDevice(Context context) {
        super(context);
    }

    @Override
    public File getDatabasePath(String name) {
        return super.getDatabasePath("other-" + name);
    }
}
