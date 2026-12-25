package dev.kadr;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Surface;
import android.view.ViewGroup;

import java.util.function.Consumer;

/** A {@link MediaEngine} that draws into Android views. */
interface VideoEngine extends MediaEngine {
    interface Factory {
        VideoEngine create(Context context, Listener listener);
    }

    /** What the next media needs besides its address; forgotten after that. */
    default void access(Access access) {}

    /** Shows the picture inside the container, which stays empty otherwise. */
    void attach(ViewGroup container);

    /** Playback goes on without a picture. */
    void detach();

    /** The same, unless the picture is shown elsewhere by now. */
    void detach(ViewGroup container);

    /** Where the picture is drawn without detours, or null. */
    default Surface surface() {
        return null;
    }

    /** The container has a new size or orientation. */
    void resized();

    /**
     * The look of text tracks inside the video, as far as the engine can do it. Takes effect when
     * media is loaded the next time.
     *
     * @param encoding of tracks that do not name one, or empty
     */
    void captions(CaptionStyle style, String encoding);

    /**
     * Reads the current frame in the given size, without subtitles.
     *
     * @param result gets null if there is no picture to read
     */
    void capture(int width, int height, Consumer<Bitmap> result);

    /** Closes the media without telling anybody. */
    default void unload() {}

    void release();
}
