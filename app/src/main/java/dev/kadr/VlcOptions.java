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
