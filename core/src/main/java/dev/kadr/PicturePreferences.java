package dev.kadr;

import java.util.Arrays;

/** How every picture is shown, until it is changed again. */
public final class PicturePreferences {
    private PicturePreferences() {}

    public static final Setting.Range BRIGHTNESS = colour("brightness", 100);
    public static final Setting.Range CONTRAST = colour("contrast", 100);
    public static final Setting.Range SATURATION = colour("saturation", 100);
    public static final Setting.Range HUE = colour("hue", 180);

    /** In percent. */
    public static final Setting.Range GAMMA =
            Setting.range(
                    "gamma",
                    Processing.MIN_GAMMA,
                    Processing.MAX_GAMMA,
                    5,
                    Processing.NEUTRAL);

    /** Read by {@link Ratio#parse}. */
    public static final Setting<String> RATIO = Setting.text("ratio", "3:2", 12);

    public static final Setting.Choice<MediaOptions.Deinterlace> DEINTERLACE =
            Setting.choice(
                    "deinterlace",
                    Arrays.asList(
                            MediaOptions.Deinterlace.AUTO,
                            MediaOptions.Deinterlace.OFF,
                            MediaOptions.Deinterlace.BLEND,
                            MediaOptions.Deinterlace.LINEAR,
                            MediaOptions.Deinterlace.BOB,
                            MediaOptions.Deinterlace.YADIF,
                            MediaOptions.Deinterlace.YADIF2X),
                    MediaOptions.Deinterlace.AUTO);

    /** Whether the display follows the pictures per second of the video. */
    public static final Setting<Boolean> FRAME_RATE = Setting.toggle("frame_rate", true);

    private static Setting.Range colour(String key, int most) {
        return Setting.range(key, -most, most, 5, 0);
    }
}
