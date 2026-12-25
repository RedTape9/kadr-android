package dev.kadr;

import java.util.*;

/** Names for what Android reports about files in numbers and MIME types. */
public final class MediaFormats {
    private static final Map<String, String> CONTAINERS = new HashMap<>();

    static {
        String[] names = {
            "mp4", "MP4", "m4v", "MP4", "quicktime", "QuickTime", "mov", "QuickTime",
            "x-matroska", "Matroska", "matroska", "Matroska", "mkv", "Matroska",
            "webm", "WebM", "mp2ts", "MPEG-TS", "ts", "MPEG-TS", "m2ts", "MPEG-TS",
            "mts", "MPEG-TS", "mp2p", "MPEG-PS", "mpeg", "MPEG-PS", "mpg", "MPEG-PS",
            "vob", "MPEG-PS", "avi", "AVI", "x-msvideo", "AVI", "flv", "FLV", "x-flv", "FLV",
            "wmv", "ASF", "asf", "ASF", "x-ms-wmv", "ASF", "3gpp", "3GP", "3gp", "3GP",
            "3g2", "3GP", "ogv", "Ogg", "ogg", "Ogg"
        };
        for (int i = 0; i < names.length; i += 2) CONTAINERS.put(names[i], names[i + 1]);
    }

    private MediaFormats() {}

    /**
     * @param mime may be null
     * @param title helps with its extension
     */
    public static String container(String mime, String title) {
        String type = mime == null ? "" : mime.substring(mime.indexOf('/') + 1);
        String known = CONTAINERS.get(type.toLowerCase(Locale.ROOT));
        if (known != null) return known;
        String extension = title.substring(title.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return CONTAINERS.getOrDefault(extension, "");
    }

    /** The numbers are those of Android's MediaFormat; 0 stands for unknown. */
    public static String colour(int standard, int transfer, int range) {
        StringJoiner parts = new StringJoiner(" · ");
        if (standard == 1) parts.add("BT.709");
        if (standard == 2 || standard == 4) parts.add("BT.601");
        if (standard == 6) parts.add("BT.2020");
        if (transfer == 3) parts.add("SDR");
        if (transfer == 6) parts.add("HDR10 (PQ)");
        if (transfer == 7) parts.add("HLG");
        if (range == 1) parts.add("full");
        if (range == 2) parts.add("limited");
        return parts.toString();
    }

    /** A file name made of the title and a time in the video. */
    public static String file(String title, long time, String extension) {
        String name =
                title.replaceAll("\\.[A-Za-z0-9]{2,5}$", "")
                        .replaceAll("[\\p{Cntrl}/\\\\:*?\"<>|.]+", " ")
                        .trim();
        if (name.length() > 80) name = name.substring(0, 80).trim();
        if (name.isEmpty()) name = "Kadr";
        long seconds = Math.max(0, time) / 1000;
        String place =
                seconds < 3600
                        ? String.format(Locale.ROOT, "%02d.%02d", seconds / 60, seconds % 60)
                        : String.format(
                                Locale.ROOT,
                                "%02d.%02d.%02d",
                                seconds / 3600,
                                seconds / 60 % 60,
                                seconds % 60);
        return name + " " + place + "." + extension;
    }
}
