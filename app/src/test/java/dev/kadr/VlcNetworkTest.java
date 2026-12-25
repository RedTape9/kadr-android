package dev.kadr;

import static org.junit.Assert.*;

import android.os.Handler;
import android.os.Looper;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Without native code these only show that LibVLC is called the way its Java part wants it. */
@RunWith(RobolectricTestRunner.class)
@Config(
        sdk = 34,
        instrumentedPackages = "org.videolan.libvlc",
        shadows = {FakeVlc.Core.class, FakeVlc.Player.class})
public class VlcNetworkTest {
    private final android.content.Context context = RuntimeEnvironment.getApplication();

    @Test
    public void shareThatCannotBeReadHasAReason() {
        SourceException failure =
                assertThrows(
                        SourceException.class,
                        () ->
                                new VlcShares(context)
                                        .list("smb://nas/", new Login("a", "b"), new Task()));
        assertEquals(SourceException.Reason.UNREACHABLE, failure.reason());
    }

    @Test
    public void searchesStartAndStop() {
        new VlcShareFinder(context, new Handler(Looper.getMainLooper()), found -> fail()).stop();
        VlcRenderers renderers = new VlcRenderers(context);
        for (int i = 0; i < 2; i++) {
            renderers.start();
            assertTrue(renderers.found().isEmpty());
            renderers.stop();
        }
        renderers.choose(new Renderer("Gone", "chromecast"));
        assertNull(renderers.chosen());
        renderers.release();
    }
}
