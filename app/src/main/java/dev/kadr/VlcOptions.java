package dev.kadr;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Translates {@link MediaOptions} into LibVLC options. */
final class VlcOptions {
    private VlcOptions() {}

    /** Picture and sound options are ignored on a single media, so they go to the instance. */
    static List<String> instance(MediaOptions.Deinterlace deinterlace) {
        List<String> result = new ArrayList<>();
        result.add("--audio-time-stretch");
        result.add("--no-video-title-show");
        switch (deinterlace) {
            case AUTO -> {}
            case OFF -> result.add("--deinterlace=0");
            case ON -> result.add("--deinterlace=1");
            default -> {
                result.add("--deinterlace=1");
                result.add("--deinterlace-mode=" + deinterlace.name().toLowerCase(Locale.ROOT));
            }
        }
        return result;
    }

    /**
     * @param audioSession lets Android's effects reach the sound; 0 if there is none
     */
    static List<String> instance(
            MediaOptions.Deinterlace deinterlace, Processing processing, int audioSession) {
        List<String> result = instance(deinterlace);
        if (audioSession > 0) result.add("--audiotrack-session-id=" + audioSession);
        // LibVLC's stereo mode 7 is mono.
        if (processing.mono()) result.add("--stereo-mode=7");
        if (processing.gamma() != Processing.NEUTRAL) {
            result.add("--video-filter=adjust");
            result.add("--gamma=" + processing.gamma() / 100f);
        }
        return result;
    }

    /**
     * The look of text tracks inside a video. LibVLC 3 reads these options when an instance is
     * made. It has none for a second track, a free place or fonts from a file.
     */
    static List<String> captions(CaptionStyle style, String encoding) {
        List<String> result = new ArrayList<>();
        if (!encoding.isEmpty()) result.add("--subsdec-encoding=" + encoding);
        CaptionStyle plain = CaptionStyle.DEFAULT;
        if (style.size() != plain.size()) result.add("--sub-text-scale=" + style.size());
        if (style.color() != plain.color()) result.add("--freetype-color=" + style.color());
        if (style.opacity() != plain.opacity())
            result.add("--freetype-opacity=" + level(style.opacity()));
        if (style.bold()) result.add("--freetype-bold");
        if (style.outline() != plain.outline())
            result.add("--freetype-outline-thickness=" + style.outline());
        if (style.outlineColor() != plain.outlineColor())
            result.add("--freetype-outline-color=" + style.outlineColor());
        if (style.shadow() != plain.shadow())
            result.add("--freetype-shadow-opacity=" + (style.shadow() == 0 ? 0 : 128));
        if (style.backgroundOpacity() > 0) {
            result.add("--freetype-background-opacity=" + level(style.backgroundOpacity()));
            result.add("--freetype-background-color=" + style.backgroundColor());
        }
        if (!style.font().isEmpty() && !style.font().startsWith(CaptionStyle.OWN_FONT))
            result.add("--freetype-font=" + style.font());
        return result;
    }

    private static int level(int percent) {
        return Math.round(percent * 2.55f);
    }

    static List<String> media(MediaOptions options) {
        List<String> result = new ArrayList<>();
        if (!options.userAgent().isEmpty())
            result.add(":http-user-agent=" + options.userAgent());
        if (!options.referer().isEmpty()) result.add(":http-referrer=" + options.referer());
        if (options.networkBuffer() > 0)
            result.add(":network-caching=" + options.networkBuffer());
        if (options.rtspOverTcp()) result.add(":rtsp-tcp");
        if (!options.proxy().isEmpty()) result.add(":http-proxy=http://" + options.proxy());
        if (options.maxHeight() > 0) {
            result.add(":preferred-resolution=" + options.maxHeight());
            result.add(":adaptive-maxheight=" + options.maxHeight());
        }
        return result;
    }

    static boolean hardware(MediaOptions options) {
        return options.hardware() && !options.deinterlace().needsSoftware();
    }
}
