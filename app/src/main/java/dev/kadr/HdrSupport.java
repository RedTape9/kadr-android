package dev.kadr;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.media.*;
import android.media.MediaCodecInfo.*;
import android.os.Build;
import android.view.Display;

import java.util.*;

/** What the device itself reports about HDR. It says nothing about how a video really looks. */
final class HdrSupport {
    private HdrSupport() {}

    @SuppressWarnings("deprecation") // The replacement needs Android 14.
    static String display(Context context) {
        Display display =
                context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Display.HdrCapabilities found = display == null ? null : display.getHdrCapabilities();
        Set<String> names = new LinkedHashSet<>();
        if (found != null)
            for (int type : found.getSupportedHdrTypes())
                switch (type) {
                    case Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> names.add("Dolby Vision");
                    case Display.HdrCapabilities.HDR_TYPE_HDR10 -> names.add("HDR10");
                    case Display.HdrCapabilities.HDR_TYPE_HLG -> names.add("HLG");
                    case Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> names.add("HDR10+");
                    default -> {}
                }
        return text(context, names);
    }

    /** Slow on some devices. */
    static String decoder(Context context) {
        Set<String> names = new TreeSet<>();
        for (MediaCodecInfo codec :
                new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (codec.isEncoder() || software(codec)) continue;
            for (String type : codec.getSupportedTypes()) names.addAll(formats(codec, type));
        }
        return text(context, names);
    }

    private static boolean software(MediaCodecInfo codec) {
        return Build.VERSION.SDK_INT >= 29
                ? codec.isSoftwareOnly()
                : codec.getName().toLowerCase(Locale.ROOT).startsWith("omx.google.");
    }

    private static Set<String> formats(MediaCodecInfo codec, String type) {
        Set<String> names = new HashSet<>();
        if (type.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION))
            names.add("Dolby Vision");
        if (!type.equalsIgnoreCase(MediaFormat.MIMETYPE_VIDEO_HEVC)) return names;
        for (CodecProfileLevel level : codec.getCapabilitiesForType(type).profileLevels) {
            if (level.profile == CodecProfileLevel.HEVCProfileMain10HDR10) names.add("HDR10");
            if (level.profile == CodecProfileLevel.HEVCProfileMain10HDR10Plus)
                names.add("HDR10+");
        }
        return names;
    }

    private static String text(Context context, Set<String> names) {
        return names.isEmpty()
                ? context.getString(R.string.hdr_none)
                : Texts.ltr(context, String.join(" · ", names));
    }
}
