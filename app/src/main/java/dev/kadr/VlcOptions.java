package dev.kadr;

import dev.kadr.sources.Login;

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
        return options.hardware() && !options.deinterlace().needsSoftware();
    }
}
