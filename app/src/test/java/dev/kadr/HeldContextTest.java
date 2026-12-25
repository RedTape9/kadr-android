package dev.kadr;

import static org.junit.Assert.*;

import android.content.*;
import android.os.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

import java.util.*;

/** Android keeps the context of some managers for as long as the app runs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class HeldContextTest {
    private static final List<String> KEPT =
            List.of(Context.UI_MODE_SERVICE, Context.CONNECTIVITY_SERVICE);
    private final Set<String> asked = new HashSet<>();

    /** Stands for a screen or a service that should go away once it is closed. */
    private final Context closing =
            new ContextWrapper(RuntimeEnvironment.getApplication()) {
                @Override
                public Object getSystemService(String name) {
                    if (KEPT.contains(name)) asked.add(name);
                    return super.getSystemService(name);
                }
            };

    @Test
    public void askingForATelevisionDoesNotKeepTheScreen() {
        assertFalse(Tv.is(closing));
        assertEquals(Set.of(), asked);
    }

    @Test
    public void watchingTheNetworkDoesNotKeepTheService() {
        new NetworkMonitor(closing, new Handler(Looper.getMainLooper()), id -> {}).stop();
        assertEquals(Set.of(), asked);
    }
}
