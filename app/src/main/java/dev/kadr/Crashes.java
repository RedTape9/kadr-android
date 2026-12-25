package dev.kadr;

import android.app.*;
import android.content.*;
import android.os.*;

import java.io.*;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** Keeps the report of the last crash on this device. It only leaves it when the user shares it. */
final class Crashes {
    private static final int LARGEST = 200_000;
    private static final String SEEN = "crash_seen";
    private final Context context;
    private final File file;
    private final PreferenceStore state;

    Crashes(Context context) {
        this.context = context;
        file = new File(context.getFilesDir(), "crash.txt");
        state = new PreferenceStore(context, "crashes");
    }

    /** From now on crashes are recorded before the system ends the app as usual. */
    void watch() {
        Thread.UncaughtExceptionHandler system = Thread.getDefaultUncaughtExceptionHandler();
        // The app keeps this object; the handler would keep the app for good.
        WeakReference<Crashes> self = new WeakReference<>(this);
        Thread.setDefaultUncaughtExceptionHandler(
                (thread, crash) -> {
                    Crashes reports = self.get();
                    if (reports != null) reports.record(crash, thread.getName());
                    if (system != null) system.uncaughtException(thread, crash);
                });
    }

    void record(Throwable crash, String thread) {
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(
                    CrashReport.of(crash, thread, facts()).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable worse) {
            // Without memory or storage there is no report, but the app must still end.
        }
    }

    private Map<String, String> facts() {
        Runtime memory = Runtime.getRuntime();
        Map<String, String> facts = new LinkedHashMap<>();
        facts.put("App", UpdateNotice.installed(context));
        facts.put("Android", Build.VERSION.RELEASE + " (" + Build.VERSION.SDK_INT + ")");
        facts.put("Device", Build.MANUFACTURER + " " + Build.MODEL);
        facts.put("Processor", String.join(", ", Build.SUPPORTED_ABIS));
        facts.put(
                "Memory",
                (memory.totalMemory() - memory.freeMemory() >> 20)
                        + " of "
                        + (memory.maxMemory() >> 20)
                        + " MB");
        facts.put(
                "Time", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date()));
        return facts;
    }

    boolean exists() {
        return file.length() > 0;
    }

    private String read() {
        try (InputStream in = new FileInputStream(file)) {
            return new String(RemoteText.bytes(in, LARGEST), StandardCharsets.UTF_8);
        } catch (IOException unreadable) {
            return "";
        }
    }

    /**
     * Mentions a new report once.
     *
     * @return whether it did
     */
    boolean mention(Screen screen) {
        String now = Long.toString(file.lastModified());
        if (!exists() || now.equals(state.read(SEEN))) return false;
        state.write(SEEN, now);
        new AlertDialog.Builder(screen)
                .setTitle(R.string.crash_title)
                .setMessage(R.string.crash_hint)
                .setNegativeButton(R.string.close, null)
                .setPositiveButton(R.string.crash_show, (d, b) -> show(screen))
                .show();
        return true;
    }

    void show(Screen screen) {
        if (!exists()) {
            screen.toast(R.string.crash_none);
            return;
        }
        String report = read();
        new AlertDialog.Builder(screen)
                .setTitle(R.string.crash_report)
                .setMessage(report)
                .setNegativeButton(R.string.close, null)
                .setNeutralButton(R.string.crash_delete, (d, b) -> delete(screen))
                .setPositiveButton(R.string.share, (d, b) -> share(screen, report))
                .show();
    }

    private void delete(Screen screen) {
        file.delete();
        if (screen instanceof SettingsActivity settings) settings.refresh();
    }

    private static void share(Screen screen, String report) {
        Intent send =
                new Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, report);
        screen.startActivity(Intent.createChooser(send, null));
    }
}
