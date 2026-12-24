package dev.kadr;

/** The size a video is meant to be shown at, after turning it and evening out its pixels. */
public record PictureSize(int width, int height) {
    public static final PictureSize UNKNOWN = new PictureSize(0, 0);

    private static final float WIDEST_WINDOW = 2.39f;

    public boolean known() {
        return width > 0 && height > 0;
    }

    /** 0 while unknown. */
    public float ratio() {
        return known() ? (float) width / height : 0;
    }

    /**
     * How a video that fits a screen has to be stretched to get another ratio and still fit.
     *
     * @param wanted width through height; 0 leaves the video as it is
     * @return factors for width and height
     */
    public float[] stretch(int screenWidth, int screenHeight, float wanted) {
        if (!known() || wanted <= 0 || screenWidth <= 0 || screenHeight <= 0)
            return new float[] {1, 1};
        float[] now = fit(ratio(), screenWidth, screenHeight);
        float[] then = fit(wanted, screenWidth, screenHeight);
        return new float[] {then[0] / now[0], then[1] / now[1]};
    }

    /**
     * The nearest shape Android allows for a small window, as width and height; 16:9 while
     * unknown.
     */
    public int[] window() {
        if (!known()) return new int[] {16, 9};
        float ratio = ratio();
        if (ratio > WIDEST_WINDOW) return new int[] {239, 100};
        if (ratio < 1 / WIDEST_WINDOW) return new int[] {100, 239};
        return new int[] {width, height};
    }

    /** Where the video is on a screen it fits into: left, top, right and bottom. */
    public int[] place(int screenWidth, int screenHeight) {
        if (!known() || screenWidth <= 0 || screenHeight <= 0)
            return new int[] {0, 0, screenWidth, screenHeight};
        float[] size = fit(ratio(), screenWidth, screenHeight);
        int x = Math.round((screenWidth - size[0]) / 2), y = Math.round((screenHeight - size[1]) / 2);
        return new int[] {x, y, screenWidth - x, screenHeight - y};
    }

    static float[] fit(float ratio, int width, int height) {
        return ratio > (float) width / height
                ? new float[] {width, width / ratio}
                : new float[] {height * ratio, height};
    }
}
