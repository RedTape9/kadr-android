package dev.kadr;

import android.view.MotionEvent;
import android.view.View;

/** Decides what touches on the video do. Another layer can take over, such as for live TV. */
interface TouchLayer {
    /**
     * @param surface covers the video; its click shows or hides the controls
     */
    boolean handle(View surface, MotionEvent event);
}
