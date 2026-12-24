package dev.kadr;

import java.util.ArrayList;
import java.util.List;

/** Translates {@link MediaOptions} into LibVLC options. */
final class VlcOptions {
    private VlcOptions() {}

    /** Picture and sound options are ignored on a single media, so they go to the instance. */
    static List<String> instance(MediaOptions.Deinterlace deinterlace) {
        List<String> result = new ArrayList<>();
        result.add("--audio-time-stretch");
        result.add("--no-video-title-show");
        switch (deinterlace) {
            case ON -> result.add("--deinterlace=1");
            case OFF -> result.add("--deinterlace=0");
            case AUTO -> {}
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
        return options.hardware() && options.deinterlace() != MediaOptions.Deinterlace.ON;
    }
}
