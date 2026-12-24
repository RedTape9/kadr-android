package dev.kadr;

/** The size a video is meant to be shown at, after turning it and evening out its pixels. */
public record PictureSize(int width, int height) {
    public static final PictureSize UNKNOWN = new PictureSize(0, 0);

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

    static float[] fit(float ratio, int width, int height) {
        return ratio > (float) width / height
                ? new float[] {width, width / ratio}
                : new float[] {height * ratio, height};
    }
}
