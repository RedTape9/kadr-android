package dev.kadr;

/** How every picture is shown, until it is changed again. */
public final class PicturePreferences {
    private PicturePreferences() {}

    /** In percent. */
    public static final Setting.Range GAMMA =
            Setting.range(
                    "gamma",
                    Processing.MIN_GAMMA,
                    Processing.MAX_GAMMA,
                    5,
                    Processing.NEUTRAL);
}
