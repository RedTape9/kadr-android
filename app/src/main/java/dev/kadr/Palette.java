package dev.kadr;

import android.content.Context;
import android.graphics.Color;
import android.util.TypedValue;

/**
 * The colours of a screen by what they are for. They come from its theme, so that dialogs and
 * controls of the system use the same ones.
 *
 * @param surface cards, fields and chosen tabs on the background
 * @param quiet signs that wait to be used; not for text
 * @param selected behind what is chosen
 * @param touch spreads from the finger
 */
record Palette(
        int background,
        int surface,
        int text,
        int muted,
        int quiet,
        int accent,
        int onAccent,
        int selected,
        int warning,
        int error,
        int touch) {
    private static final float SELECTED = .18f;

    static Palette of(Context themed) {
        int background = color(themed, R.attr.kadrBackground);
        int accent = color(themed, R.attr.kadrAccent);
        return new Palette(
                background,
                color(themed, R.attr.kadrSurface),
                color(themed, R.attr.kadrText),
                color(themed, R.attr.kadrMuted),
                color(themed, R.attr.kadrQuiet),
                accent,
                color(themed, R.attr.kadrOnAccent),
                mix(accent, background, SELECTED),
                color(themed, R.attr.kadrWarning),
                color(themed, R.attr.kadrError),
                color(themed, R.attr.kadrTouch));
    }

    private static int color(Context themed, int role) {
        TypedValue value = new TypedValue();
        if (!themed.getTheme().resolveAttribute(role, value, true))
            throw new IllegalStateException("The theme lacks a colour");
        return value.data;
    }

    /**
     * @param share of the first colour
     */
    static int mix(int over, int under, float share) {
        return Color.rgb(
                Math.round(Color.red(over) * share + Color.red(under) * (1 - share)),
                Math.round(Color.green(over) * share + Color.green(under) * (1 - share)),
                Math.round(Color.blue(over) * share + Color.blue(under) * (1 - share)));
    }
}
