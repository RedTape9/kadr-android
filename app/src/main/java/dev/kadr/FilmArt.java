package dev.kadr;

import android.content.Context;
import android.graphics.*;
import android.view.View;

final class FilmArt extends View {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path peaks = new Path(), play = new Path(), sparkle = new Path();
    private static final float[][] STARS = {{100, -42, 10}, {-104, 33, 7}, {83, 75, 5}};

    private final Palette colors;

    FilmArt(Context context) {
        super(context);
        colors = Palette.of(context);
    }

    private int shade(float share) {
        return Palette.mix(colors.accent(), colors.background(), share);
    }

    protected void onDraw(Canvas c) {
        float s = Math.min(getWidth() / 260f, getHeight() / 184f);
        c.translate(getWidth() / 2f, getHeight() / 2f);
        c.scale(s, s);
        p.setColor(shade(.08f));
        c.drawCircle(0, 0, 89, p);
        c.rotate(-12);
        p.setColor(shade(.35f));
        c.drawRoundRect(-91, -56, 78, 46, 15, 15, p);
        c.rotate(18);
        p.setColor(colors.accent());
        c.drawRoundRect(-81, -51, 88, 55, 14, 14, p);
        p.setColor(shade(.2f));
        c.drawRoundRect(-74, -37, 81, 41, 9, 9, p);
        for (int i = -65; i < 80; i += 18) {
            c.drawRoundRect(i, -46, i + 9, -41, 2, 2, p);
            c.drawRoundRect(i, 45, i + 9, 50, 2, 2, p);
        }
        p.setColor(shade(.52f));
        peaks.reset();
        peaks.moveTo(-74, 23);
        peaks.lineTo(-42, -9);
        peaks.lineTo(-4, 21);
        peaks.lineTo(39, -18);
        peaks.lineTo(81, 18);
        peaks.lineTo(81, 33);
        peaks.quadTo(81, 41, 73, 41);
        peaks.lineTo(-66, 41);
        peaks.quadTo(-74, 41, -74, 33);
        peaks.close();
        c.drawPath(peaks, p);
        c.rotate(-6);
        p.setColor(colors.warning());
        c.drawCircle(-51, -26, 7, p);
        p.setColor(colors.background());
        c.drawCircle(3, 2, 26, p);
        p.setColor(colors.accent());
        play.reset();
        play.moveTo(-3, -9);
        play.lineTo(14, 2);
        play.lineTo(-3, 13);
        play.close();
        c.drawPath(play, p);
        for (float[] star : STARS) {
            c.save();
            c.translate(star[0], star[1]);
            float r = star[2];
            sparkle.reset();
            sparkle.moveTo(0, -r);
            sparkle.quadTo(0, 0, r, 0);
            sparkle.quadTo(0, 0, 0, r);
            sparkle.quadTo(0, 0, -r, 0);
            sparkle.quadTo(0, 0, 0, -r);
            c.drawPath(sparkle, p);
            c.restore();
        }
    }
}
