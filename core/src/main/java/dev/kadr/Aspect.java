package dev.kadr;

/** Names are stored, so they must not change. */
public enum Aspect {
    FIT(0),
    CROP(0),
    STRETCH(0),
    ORIGINAL(0),
    RATIO_16_9(16 / 9f),
    RATIO_4_3(4 / 3f),
    RATIO_16_10(1.6f),
    RATIO_5_4(1.25f),
    RATIO_2_1(2),
    RATIO_221_1(2.21f),
    RATIO_235_1(2.35f),
    RATIO_239_1(2.39f),
    RATIO_1_1(1),
    RATIO_21_9(21 / 9f),
    /** The engine's own {@link MediaEngine#ratio}. */
    CUSTOM(0);

    private final float ratio;

    Aspect(float ratio) {
        this.ratio = ratio;
    }

    /** Width through height, or 0 if it depends on the video or the screen. */
    public float ratio() {
        return ratio;
    }
}
