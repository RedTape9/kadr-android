package dev.kadr;

/** Black margins that are part of the video, as shares of its height and width. */
public record BlackBars(float top, float bottom, float left, float right) {
    /** What a completely dark frame tells. */
    public static final BlackBars UNKNOWN = new BlackBars(1, 1, 1, 1);

    private static final int DARK = 28;
    private static final float LEAST = .02f;

    /**
     * @param pixels one frame in ARGB, row by row
     */
    public static BlackBars find(int[] pixels, int width, int height) {
        int top = 0, bottom = 0, left = 0, right = 0;
        while (top < height && dark(pixels, top * width, 1, width)) top++;
        if (top == height) return UNKNOWN;
        while (dark(pixels, (height - 1 - bottom) * width, 1, width)) bottom++;
        while (dark(pixels, left, width, height)) left++;
        while (dark(pixels, width - 1 - right, width, height)) right++;
        return new BlackBars(
                share(top, height),
                share(bottom, height),
                share(left, width),
                share(right, width));
    }

    private static float share(int lines, int all) {
        float share = (float) lines / all;
        return share < LEAST ? 0 : share;
    }

    /** Forgives single bright pixels, which badly compressed bars contain. */
    private static boolean dark(int[] pixels, int first, int step, int count) {
        int bright = 0;
        for (int i = 0; i < count; i++) {
            int pixel = pixels[first + i * step];
            int most =
                    Math.max(pixel >> 16 & 255, Math.max(pixel >> 8 & 255, pixel & 255));
            if (most > DARK) bright++;
        }
        return bright <= count / 50;
    }

    /** The bars that both frames have. */
    public BlackBars and(BlackBars other) {
        return new BlackBars(
                Math.min(top, other.top),
                Math.min(bottom, other.bottom),
                Math.min(left, other.left),
                Math.min(right, other.right));
    }

    public boolean none() {
        return equals(UNKNOWN) || top + bottom + left + right == 0;
    }

    /** Width through height of what is left. */
    public float ratio(PictureSize video) {
        return video.ratio() * (1 - left - right) / (1 - top - bottom);
    }

    /** Fills as much of the screen as possible without cutting off any of the picture. */
    public Zoom zoom(PictureSize video, int screenWidth, int screenHeight) {
        if (none() || !video.known() || screenWidth <= 0 || screenHeight <= 0) return Zoom.NONE;
        float[] shown = PictureSize.fit(video.ratio(), screenWidth, screenHeight);
        float factor =
                Math.min(
                        screenWidth / (shown[0] * (1 - left - right)),
                        screenHeight / (shown[1] * (1 - top - bottom)));
        return new Zoom(
                factor,
                (right - left) / 2 * factor * shown[0] / screenWidth,
                (bottom - top) / 2 * factor * shown[1] / screenHeight);
    }
}
