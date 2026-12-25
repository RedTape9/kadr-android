package dev.kadr;

import android.content.Context;
import android.view.ViewGroup;

/** A {@link MediaEngine} that draws into Android views. */
interface VideoEngine extends MediaEngine {
    interface Factory {
        VideoEngine create(Context context, Listener listener);
    }

    /** Shows the picture inside the container, which stays empty otherwise. */
    void attach(ViewGroup container);

    /** Playback goes on without a picture. */
    void detach();

    /** The container has a new size or orientation. */
    void resized();

    /**
     * The look of text tracks inside the video, as far as the engine can do it. Takes effect when
     * media is loaded the next time.
     *
     * @param encoding of tracks that do not name one, or empty
     */
    void captions(CaptionStyle style, String encoding);

    void release();
}
