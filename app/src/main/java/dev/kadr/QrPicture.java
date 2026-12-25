package dev.kadr;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Draws a {@link QrCode} in whole pixels with the light edge that cameras need. */
final class QrPicture extends Drawable {
    private static final int EDGE = 4;
    private final QrCode code;
    private final Paint paint = new Paint();

    QrPicture(QrCode code) {
        this.code = code;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect area = getBounds();
        paint.setColor(0xffffffff);
        canvas.drawRect(area, paint);
        paint.setColor(0xff000000);
        int all = code.size + 2 * EDGE;
        int dot = Math.min(area.width(), area.height()) / all;
        int left = area.left + (area.width() - dot * code.size) / 2;
        int top = area.top + (area.height() - dot * code.size) / 2;
        for (int y = 0; y < code.size; y++)
            for (int x = 0; x < code.size; x++)
                if (code.dark(x, y))
                    canvas.drawRect(
                            left + x * dot,
                            top + y * dot,
                            left + (x + 1) * dot,
                            top + (y + 1) * dot,
                            paint);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
