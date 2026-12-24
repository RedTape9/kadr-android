package dev.kadr.sources;

import java.util.*;

/** What file names tell. */
public final class Files {
    private static final Set<String> VIDEOS =
            words(
                    "mp4 mkv avi webm flv m4v mov 3gp mpg mpeg m2ts ts vob wmv ogv divx asf 3g2 mts"
                            + " f4v rmvb mxf hevc h264 h265 m2v mpeg4 mk3d mka rm dv mpegts m2t ogm"
                            + " qt av1");
    private static final Set<String> SUBTITLES = words("srt ass ssa vtt sub smi ttml");

    private Files() {}

    private static Set<String> words(String list) {
        return new HashSet<>(Arrays.asList(list.split(" ")));
    }

    static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** A usual extension for a MIME type. */
    public static String extensionOf(String type) {
        return switch (type.split(";")[0].trim().toLowerCase(Locale.ROOT)) {
            case "video/mp4", "video/x-m4v" -> "mp4";
            case "video/x-msvideo", "video/avi", "video/divx" -> "avi";
            case "video/mpeg" -> "mpg";
            case "video/mp2t", "video/vnd.dlna.mpeg-tts" -> "ts";
            case "video/webm" -> "webm";
            case "video/quicktime" -> "mov";
            case "video/x-ms-wmv" -> "wmv";
            case "video/x-flv" -> "flv";
            case "text/vtt" -> "vtt";
            case "text/srt", "application/x-subrip", "text/plain" -> "srt";
            default -> "mkv";
        };
    }

    static Entry.Kind kind(String name) {
        String extension = extension(name);
        if (VIDEOS.contains(extension)) return Entry.Kind.VIDEO;
        return SUBTITLES.contains(extension) ? Entry.Kind.SUBTITLE : Entry.Kind.OTHER;
    }

    private static String base(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }

    /** Subtitles named like the video, such as film.srt or film.de.srt, the best match first. */
    static List<Entry> subtitles(String video, List<Entry> siblings) {
        String wanted = base(video).toLowerCase(Locale.ROOT);
        List<Entry> result = new ArrayList<>();
        for (Entry entry : siblings) {
            String name = base(entry.title()).toLowerCase(Locale.ROOT);
            boolean same = name.equals(wanted) || name.startsWith(wanted + ".");
            if (entry.kind() == Entry.Kind.SUBTITLE && same) result.add(entry);
        }
        result.sort(Comparator.comparingInt(entry -> entry.title().length()));
        return result;
    }

    static void sort(List<Entry> entries) {
        java.text.Collator order = java.text.Collator.getInstance();
        entries.sort(
                Comparator.comparing((Entry entry) -> !entry.folder())
                        .thenComparing(Entry::title, (a, b) -> natural(a, b, order)));
    }

    /** Episode 2 comes before episode 10. */
    private static int natural(String a, String b, java.text.Collator order) {
        String[] left = parts(a), right = parts(b);
        for (int i = 0; i < Math.min(left.length, right.length); i++) {
            boolean numbers = digits(left[i]) && digits(right[i]);
            int result =
                    numbers
                            ? new java.math.BigInteger(left[i])
                                    .compareTo(new java.math.BigInteger(right[i]))
                            : order.compare(left[i], right[i]);
            if (result != 0) return result;
        }
        return Integer.compare(left.length, right.length);
    }

    private static String[] parts(String text) {
        return text.split("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)");
    }

    private static boolean digits(String text) {
        return text.matches("[0-9]{1,30}");
    }
}
