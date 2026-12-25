package dev.kadr;

import android.graphics.Bitmap;
import android.os.Handler;
import android.view.*;

import java.util.function.Consumer;

/** Reads the frame a view is showing, without anything on top of it. */
final class FrameGrabber {
    private FrameGrabber() {}

    /**
     * @param view a SurfaceView or TextureView
     * @param result gets null if there is no frame
     */
    static void grab(
            View view, int width, int height, Handler handler, Consumer<Bitmap> result) {
        if (width <= 0 || height <= 0) {
            result.accept(null);
            return;
        }
        try {
            Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            if (view instanceof TextureView texture && texture.isAvailable())
                result.accept(texture.getBitmap(image));
            else if (view instanceof SurfaceView surface && surface.getHolder().getSurface().isValid())
                PixelCopy.request(
                        surface,
                        image,
                        code -> result.accept(code == PixelCopy.SUCCESS ? image : null),
                        handler);
            else result.accept(null);
        } catch (IllegalArgumentException | OutOfMemoryError unavailable) {
            result.accept(null);
        }
    }
}
