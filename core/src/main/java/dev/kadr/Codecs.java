package dev.kadr;

import java.util.Locale;

/** Short names for what engines describe at length. */
public final class Codecs {
    // The first match counts, so special names come before general ones.
    private static final String[][] NAMES = {
        {"e-ac3", "E-AC-3"}, {"eac3", "E-AC-3"}, {"a/52 b", "E-AC-3"},
        {"ac3", "AC-3"}, {"ac-3", "AC-3"}, {"a52", "AC-3"}, {"a/52", "AC-3"},
        {"ac-4", "AC-4"}, {"truehd", "TrueHD"}, {"dts", "DTS"}, {"aac", "AAC"},
        {"layer 3", "MP3"}, {"mpeg audio", "MP2"}, {"opus", "Opus"}, {"vorbis", "Vorbis"},
        {"flac", "FLAC"}, {"alac", "ALAC"}, {"pcm", "PCM"},
        {"hevc", "HEVC"}, {"h.265", "HEVC"}, {"h265", "HEVC"},
        {"h264", "H.264"}, {"h.264", "H.264"}, {"avc", "H.264"},
        {"av1", "AV1"}, {"vp9", "VP9"}, {"vp8", "VP8"},
        {"mpeg-1/2 video", "MPEG-2"}, {"mpeg-2", "MPEG-2"}, {"mpeg-4 video", "MPEG-4"}
    };

    private Codecs() {}

    public static String name(String description) {
        String lower = description.toLowerCase(Locale.ROOT);
        for (String[] entry : NAMES) if (lower.contains(entry[0])) return entry[1];
        return description;
    }

    public static String channels(int count) {
        if (count <= 0) return "";
        boolean bass = count == 6 || count == 7 || count == 8;
        return bass ? count - 1 + ".1" : count + ".0";
    }
}
