package dev.kadr;

import static org.junit.Assert.*;

import android.app.*;
import android.content.*;
import android.view.*;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

/** Opens the screens the way Android does, which knows only those in the manifest. */
@RunWith(AndroidJUnit4.class)
public class NavigationTest {
    private static final long PATIENCE = 30_000;
    private final Instrumentation test = InstrumentationRegistry.getInstrumentation();
    private final Context context = test.getTargetContext();

    @Test
    public void everyAreaOpensFromTheBar() {
        for (Destination target : Destination.values()) {
            if (target == Destination.LIBRARY) continue;
            Activity library = start(LibraryActivity.class);
            Instrumentation.ActivityMonitor opened =
                    test.addMonitor(target.screen.getName(), null, false);
            test.runOnMainSync(
                    () -> assertTrue(item(library, context.getString(target.label)).performClick()));
            Activity screen = opened.waitForActivityWithTimeout(PATIENCE);
            assertNotNull(target + " did not open", screen);
            test.removeMonitor(opened);
            close(screen);
            close(library);
        }
    }

    @Test
    public void everyOtherScreenOpens() {
        for (Class<? extends Activity> screen :
                List.of(
                        SourcesActivity.class,
                        DownloadsActivity.class,
                        GuideActivity.class,
                        RemindersActivity.class,
                        RecordingsActivity.class,
                        ProfilesActivity.class,
                        MultiActivity.class,
                        HistoryActivity.class,
                        PrivateActivity.class)) close(start(screen));
    }

    private Activity start(Class<? extends Activity> screen) {
        return test.startActivitySync(
                new Intent(context, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void close(Activity screen) {
        test.runOnMainSync(screen::finish);
        test.waitForIdleSync();
    }

    private static View item(Activity screen, String name) {
        View found = item(screen.getWindow().getDecorView(), name);
        assertNotNull("No item " + name, found);
        return found;
    }

    private static View item(View view, String name) {
        if (view.isClickable() && name.contentEquals(String.valueOf(view.getContentDescription())))
            return view;
        if (view instanceof ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = item(group.getChildAt(i), name);
                if (found != null) return found;
            }
        return null;
    }
}
