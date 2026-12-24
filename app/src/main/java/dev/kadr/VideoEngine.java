package dev.kadr;

import android.content.Context;
import android.view.ViewGroup;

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

    /** The container has a new size or orientation. */
    void resized();

    void release();
}
