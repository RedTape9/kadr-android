package dev.kadr.sources;

import java.util.*;

/** Names of video formats. Devices use several for the same. */
public final class VideoTypes {
    private static final List<List<String>> SAME =
            List.of(
                    List.of("video/mp4", "video/x-m4v", "video/m4v"),
                    List.of("video/x-matroska", "video/x-mkv", "video/mkv", "video/matroska"),
                    List.of("video/x-msvideo", "video/avi", "video/msvideo", "video/divx", "video/x-divx"),
                    List.of("video/mp2t", "video/vnd.dlna.mpeg-tts", "video/mpeg-tts", "video/ts"),
                    List.of("video/mpeg", "video/mpeg2", "video/mpg"),
                    List.of("video/quicktime", "video/mov"),
                    List.of("video/x-ms-wmv", "video/x-ms-asf"),
                    List.of("video/x-flv", "video/flv"),
                    List.of("video/3gpp", "video/3gp"));

    private VideoTypes() {}

    /** By the extension of a name, or empty. */
    static String ofName(String name) {
        return switch (Files.extension(name)) {
            case "mp4", "m4v", "f4v" -> "video/mp4";
            case "mkv", "mk3d" -> "video/x-matroska";
            case "webm" -> "video/webm";
            case "avi", "divx" -> "video/x-msvideo";
            case "ts", "m2ts", "mts", "m2t", "mpegts" -> "video/mp2t";
            case "mpg", "mpeg", "vob", "m2v" -> "video/mpeg";
            case "mov", "qt" -> "video/quicktime";
            case "wmv", "asf" -> "video/x-ms-wmv";
            case "flv" -> "video/x-flv";
            case "3gp", "3g2" -> "video/3gpp";
            default -> "";
        };
    }

    /** What a server says, unless it says nothing useful. Lists of further addresses are no video. */
    public static String of(String said, String name) {
        String type = said.split(";")[0].trim().toLowerCase(Locale.ROOT);
        boolean list = type.contains("mpegurl") || type.contains("dash+xml");
        if (list || Files.extension(name).matches("m3u8?|mpd")) return "";
        if (type.startsWith("video/") && !type.equals("video/*")) return type;
        return type.startsWith("audio/") || type.startsWith("text/html") ? "" : ofName(name);
    }

    /**
     * The name a device uses for a format.
     *
     * @param accepted types in lower case; if there are none nobody knows
     * @return null if the device does not play it
     */
    static String choose(String type, Collection<String> accepted) {
        if (accepted.isEmpty() || accepted.contains(type)) return type;
        for (List<String> names : SAME)
            if (names.contains(type))
                for (String name : names) if (accepted.contains(name)) return name;
        return accepted.contains("*") || accepted.contains("video/*") ? type : null;
    }
}
