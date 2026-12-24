package dev.kadr;

/**
 * Changes to the finished picture that apply while playing. Colours range from -100 to 100, the
 * hue from -180 to 180 degrees; 0 changes nothing.
 *
 * @param rotation 0, 90, 180 or 270 degrees clockwise
 */
public record Look(
        int rotation, boolean mirrored, int brightness, int contrast, int saturation, int hue) {
    public static final Look PLAIN = new Look(0, false, 0, 0, 0, 0);
    private static final float RED = .213f, GREEN = .715f, BLUE = .072f;

    public Look {
        rotation = Math.floorMod(rotation / 90, 4) * 90;
        brightness = limit(brightness, 100);
        contrast = limit(contrast, 100);
        saturation = limit(saturation, 100);
        hue = limit(hue, 180);
    }

    private static int limit(int value, int most) {
        return Math.max(-most, Math.min(most, value));
    }

    public Look turned() {
        return new Look(rotation + 90, mirrored, brightness, contrast, saturation, hue);
    }

    public Look withMirrored(boolean value) {
        return new Look(rotation, value, brightness, contrast, saturation, hue);
    }

    public Look withColours(int brightness, int contrast, int saturation, int hue) {
        return new Look(rotation, mirrored, brightness, contrast, saturation, hue);
    }

    public boolean coloured() {
        return brightness != 0 || contrast != 0 || saturation != 0 || hue != 0;
    }

    /** The cheapest way to show a video can do none of this. */
    public boolean needsTexture() {
        return rotation != 0 || mirrored || coloured();
    }

    /** Four rows of five numbers for red, green, blue and alpha, as Android expects them. */
    public float[] matrix() {
        return multiply(contrastAndBrightness(), multiply(saturationMatrix(), hueMatrix()));
    }

    private float[] contrastAndBrightness() {
        // Up to three times the contrast, around the middle grey.
        float scale = contrast < 0 ? 1 + contrast / 100f : 1 + contrast / 50f;
        float offset = 127.5f * (1 - scale) + brightness * 1.275f;
        return new float[] {
            scale, 0, 0, 0, offset, 0, scale, 0, 0, offset, 0, 0, scale, 0, offset, 0, 0, 0, 1, 0
        };
    }

    private float[] saturationMatrix() {
        float s = saturation < 0 ? 1 + saturation / 100f : 1 + saturation / 50f;
        float r = RED * (1 - s), g = GREEN * (1 - s), b = BLUE * (1 - s);
        return new float[] {
            r + s, g, b, 0, 0, r, g + s, b, 0, 0, r, g, b + s, 0, 0, 0, 0, 0, 1, 0
        };
    }

    /** Turns the colours around grey and keeps their brightness. */
    private float[] hueMatrix() {
        float c = (float) Math.cos(Math.toRadians(hue));
        float s = (float) Math.sin(Math.toRadians(hue));
        return new float[] {
            RED + c * (1 - RED) - s * RED,
            GREEN - c * GREEN - s * GREEN,
            BLUE - c * BLUE + s * (1 - BLUE),
            0,
            0,
            RED - c * RED + s * .143f,
            GREEN + c * (1 - GREEN) + s * .140f,
            BLUE - c * BLUE - s * .283f,
            0,
            0,
            RED - c * RED - s * (1 - RED),
            GREEN - c * GREEN + s * GREEN,
            BLUE + c * (1 - BLUE) + s * BLUE,
            0,
            0,
            0,
            0,
            0,
            1,
            0
        };
    }

    /** Applies the second matrix first. */
    private static float[] multiply(float[] first, float[] second) {
        float[] result = new float[20];
        for (int row = 0; row < 4; row++)
            for (int column = 0; column < 5; column++) {
                float sum = column == 4 ? first[row * 5 + 4] : 0;
                for (int i = 0; i < 4; i++) sum += first[row * 5 + i] * second[i * 5 + column];
                result[row * 5 + column] = sum;
            }
        return result;
    }
}
