package dev.kadr;

import android.graphics.Bitmap;
import android.os.*;
import android.view.View;

/** Looks for black bars in a few frames and offers to cut them off. */
final class BarFinder extends PlayerMenu {
    private static final int FRAMES = 3, PAUSE = 400, WIDTH = 320;
    private final Handler handler = new Handler(Looper.getMainLooper());

    BarFinder(PlayerActivity screen) {
        super(screen);
    }

    void find() {
        next(session().current(), BlackBars.UNKNOWN, FRAMES);
    }

    private void next(String uri, BlackBars found, int left) {
        if (!screen.ready() || !uri.equals(session().current())) return;
        PictureSize size = engine().size();
        int height = size.known() ? Math.max(1, Math.round(WIDTH / size.ratio())) : 0;
        engine().capture(
                        WIDTH,
                        height,
                        image -> {
                            if (image == null) {
                                screen.toast(R.string.picture_unreadable);
                                return;
                            }
                            BlackBars bars = found.and(read(image));
                            if (left > 1)
                                handler.postDelayed(() -> next(uri, bars, left - 1), PAUSE);
                            else suggest(uri, bars, size);
                        });
    }

    private static BlackBars read(Bitmap image) {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = new int[width * height];
        image.getPixels(pixels, 0, width, 0, 0, width, height);
        image.recycle();
        return BlackBars.find(pixels, width, height);
    }

    private void suggest(String uri, BlackBars bars, PictureSize size) {
        if (screen.isFinishing() || screen.isDestroyed()) return;
        if (bars.none()) {
            screen.toast(R.string.bars_none);
            return;
        }
        confirm(
                text(R.string.bars_remove),
                text(R.string.bars_found, Texts.ratio(screen, bars.ratio(size))),
                () -> {
                    if (!uri.equals(session().current())) return;
                    View area = screen.videoArea();
                    service().preferences.chooseScale(Aspect.FIT);
                    engine().zoom(bars.zoom(size, area.getWidth(), area.getHeight()));
                },
                () -> {});
    }
}
