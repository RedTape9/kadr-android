package dev.kadr;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * A file that belongs to videos: a subtitle, a picture or a description.
 *
 * @param path subfolders above the file, separated by "/"
 */
public record SideFile(String uri, String name, String path) {
    private static final List<String> SUBTITLES =
            Arrays.asList("srt", "vtt", "ass", "ssa", "sub", "smi", "ttml");
    private static final List<String> PICTURES = Arrays.asList("jpg", "jpeg", "png", "webp");

    static String extension(String name) {
        return name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    /** Without the last ending. */
    static String stem(String name) {
        int dot = name.lastIndexOf('.');
        return (dot > 0 ? name.substring(0, dot) : name).toLowerCase(Locale.ROOT);
    }

    public static boolean known(String name) {
        String ending = extension(name);
        return SUBTITLES.contains(ending) || PICTURES.contains(ending) || ending.equals("nfo");
    }

    public boolean subtitle() {
        return SUBTITLES.contains(extension(name));
    }

    boolean picture() {
        return PICTURES.contains(extension(name));
    }

    boolean description() {
        return extension(name).equals("nfo");
    }
}
