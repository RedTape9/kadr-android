package dev.kadr;

import android.content.Context;
import android.net.Uri;

import androidx.core.content.FileProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import java.io.*;

final class Fixtures {
    private Fixtures() {}

    /** Copies a bundled sample to where the app can open it. */
    static Uri open(String name) throws IOException {
        File file = new File(folder(), name);
        try (InputStream in =
                        InstrumentationRegistry.getInstrumentation()
                                .getContext()
                                .getAssets()
                                .open(name);
                FileOutputStream out = new FileOutputStream(file)) {
            byte[] data = new byte[8192];
            for (int n; (n = in.read(data)) != -1; ) out.write(data, 0, n);
        }
        return uri(file);
    }

    static Uri missing() {
        return uri(new File(folder(), "missing.mkv"));
    }

    private static File folder() {
        File folder = new File(context().getCacheDir(), "fixtures");
        folder.mkdirs();
        return folder;
    }

    private static Uri uri(File file) {
        return FileProvider.getUriForFile(
                context(), context().getPackageName() + ".fixtures", file);
    }

    static Context context() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }
}
