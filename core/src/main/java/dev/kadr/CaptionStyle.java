package dev.kadr;

import java.util.*;

/**
 * How subtitles look. Colours are 0xRRGGBB, shares are percent.
 *
 * @param font name of a family, name of a file of the app behind {@link #OWN_FONT}, or empty
 * @param outline width in hundredths of the text size
 * @param shadow offset in hundredths of the text size
 * @param height where the lower edge of the text lies on the screen, or {@link #AUTO} for the
 *     lower edge of the picture
 */
public record CaptionStyle(
        String font,
        int size,
        int color,
        int opacity,
        boolean bold,
        int outline,
        int outlineColor,
        int shadow,
        int backgroundColor,
        int backgroundOpacity,
        int height) {
    public static final int AUTO = -1;
    public static final String OWN_FONT = "file:";
    public static final List<String> FONTS =
            Arrays.asList("", "serif", "monospace", "sans-serif-condensed", "casual");
    public static final List<Integer> COLORS =
            Arrays.asList(
                    0xffffff, 0xffff00, 0xffe9b0, 0xffa500, 0xff5050, 0xff80c0, 0xb090ff, 0x60b0ff,
                    0x40e0e0, 0x60e060, 0xc0c0c0, 0x808080, 0x000000);

    public static final Setting<String> FONT = Setting.text("caption_font", "", 100);
    public static final Setting.Range SIZE = Setting.range("caption_size", 50, 250, 5, 100);
    public static final Setting.Choice<Integer> COLOR =
            Setting.choice("caption_color", COLORS, 0xffffff);
    public static final Setting.Range OPACITY = Setting.range("caption_opacity", 10, 100, 5, 100);
    public static final Setting<Boolean> BOLD = Setting.toggle("caption_bold", false);
    public static final Setting.Range OUTLINE = Setting.range("caption_outline", 0, 20, 1, 6);
    public static final Setting.Choice<Integer> OUTLINE_COLOR =
            Setting.choice("caption_outline_color", COLORS, 0x000000);
    public static final Setting.Range SHADOW = Setting.range("caption_shadow", 0, 20, 1, 4);
    public static final Setting.Choice<Integer> BACKGROUND_COLOR =
            Setting.choice("caption_background_color", COLORS, 0x000000);
    public static final Setting.Range BACKGROUND =
            Setting.range("caption_background", 0, 100, 5, 0);
    public static final Setting.Range HEIGHT = Setting.range("caption_height", AUTO, 100, 1, AUTO);

    public static final List<Setting<?>> SETTINGS =
            Arrays.asList(
                    FONT, SIZE, COLOR, OPACITY, BOLD, OUTLINE, OUTLINE_COLOR, SHADOW,
                    BACKGROUND_COLOR, BACKGROUND, HEIGHT);

    public static final CaptionStyle DEFAULT =
            new CaptionStyle("", 100, 0xffffff, 100, false, 6, 0, 4, 0, 0, AUTO);

    public static CaptionStyle of(Settings settings) {
        return new CaptionStyle(
                settings.get(FONT),
                settings.get(SIZE),
                settings.get(COLOR),
                settings.get(OPACITY),
                settings.get(BOLD),
                settings.get(OUTLINE),
                settings.get(OUTLINE_COLOR),
                settings.get(SHADOW),
                settings.get(BACKGROUND_COLOR),
                settings.get(BACKGROUND),
                settings.get(HEIGHT));
    }

    /** The colour with its opacity as Android wants it. */
    public static int argb(int color, int percent) {
        return Math.round(percent * 2.55f) << 24 | color;
    }
}
