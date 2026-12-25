package dev.kadr;

import dev.kadr.sources.Login;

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

    /** For an instance that plays nothing. LibVLC adds to the list, so it is a new one each time. */
    static List<String> quiet() {
        return new ArrayList<>(List.of("--quiet"));
    }

    /** LibVLC would ask before it converts and give up without an answer; Kadr warns by itself. */
    static List<String> withRenderers(List<String> instance) {
        List<String> result = new ArrayList<>(instance);
        result.add("--sout-chromecast-show-perf-warning=0");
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

    /**
     * Logins go here, because LibVLC writes addresses into the system log.
     *
     * @param address of the media, which decides on the names of the options
     */
    static List<String> login(String address, Login login) {
        List<String> result = new ArrayList<>();
        String scheme = address.split(":", 2)[0];
        if (login.empty() || !scheme.equals("smb") && !scheme.equals("sftp")) return result;
        String user = login.user();
        // A domain in front of a backslash is how Windows writes it.
        int domain = scheme.equals("smb") ? user.indexOf('\\') : -1;
        if (domain >= 0) result.add(":smb-domain=" + user.substring(0, domain));
        result.add(":" + scheme + "-user=" + user.substring(domain + 1));
        result.add(":" + scheme + "-pwd=" + login.password());
        return result;
    }

    static boolean hardware(MediaOptions options) {
        return options.hardware() && options.deinterlace() != MediaOptions.Deinterlace.ON;
    }
}
