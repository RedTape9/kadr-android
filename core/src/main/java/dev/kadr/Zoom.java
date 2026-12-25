package dev.kadr;

/**
 * Enlarges the picture around the centre of the screen.
 *
 * @param x how far the picture is moved to the right as a share of the width
 * @param y how far it is moved down as a share of the height
 */
public record Zoom(float factor, float x, float y) {
    public static final Zoom NONE = new Zoom(1, 0, 0);
    /** Nobody means to enlarge by less. */
    private static final float LEAST = 1.04f;

    public Zoom {
        factor = Float.isFinite(factor) ? Math.min(MediaEngine.MAX_ZOOM, factor) : 1;
        if (factor < LEAST) factor = 1;
        float limit = (factor - 1) / 2;
        x = limit(x, limit);
        y = limit(y, limit);
    }

    private static float limit(float value, float limit) {
        // Adding zero turns -0 into 0, which records compare as different.
        return Float.isFinite(value) ? Math.max(-limit, Math.min(limit, value)) + 0f : 0;
    }

    /**
     * Keeps the given point where it is.
     *
     * @param focusX distance from the centre as a share of the width
     * @param focusY distance from the centre as a share of the height
     */
    public Zoom pinch(float scale, float focusX, float focusY) {
        return new Pinch(this).pinch(scale, focusX, focusY);
    }

    public Zoom move(float acrossX, float acrossY) {
        return new Zoom(factor, x + acrossX, y + acrossY);
    }

    /** Remembers steps too small to be seen until they add up. */
    public static final class Pinch {
        private float factor;
        private Zoom zoom;

        public Pinch(Zoom from) {
            zoom = from;
            factor = from.factor;
        }

        public Zoom pinch(float scale, float focusX, float focusY) {
            factor = Math.max(.9f, Math.min(MediaEngine.MAX_ZOOM, factor * scale));
            float before = zoom.factor;
            float change = new Zoom(factor, 0, 0).factor / before;
            zoom =
                    new Zoom(
                            factor,
                            focusX + (zoom.x - focusX) * change,
                            focusY + (zoom.y - focusY) * change);
            return zoom;
        }

        public Zoom move(float acrossX, float acrossY) {
            return zoom = zoom.move(acrossX, acrossY);
        }
    }
}
