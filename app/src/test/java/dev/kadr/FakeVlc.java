package dev.kadr;

import org.robolectric.annotation.*;
import org.videolan.libvlc.*;
import org.videolan.libvlc.util.*;

/** Replaces what needs native code or a real surface; Robolectric stubs the native methods. */
final class FakeVlc {
    @Implements(LibVLC.class)
    public static class Core {
        @Implementation
        protected static void loadLibraries() {}
    }

    @Implements(MediaPlayer.class)
    public static class Player {
        @Implementation
        protected void attachViews(
                VLCVideoLayout surface,
                DisplayManager display,
                boolean subtitles,
                boolean texture) {}

        @Implementation
        protected void detachViews() {}
    }
}
