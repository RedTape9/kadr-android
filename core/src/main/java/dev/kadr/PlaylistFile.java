package dev.kadr;

import java.util.*;

/**
 * A playlist as exchanged with other programs.
 *
 * @param name may be empty
 */
public record PlaylistFile(String name, List<Entry> entries) {
    /**
     * @param address as written in the file: a URL, or a path that may be relative
     * @param title may be empty
     * @param length in milliseconds, 0 if unknown
     */
    public record Entry(String address, String title, long length) {}

    public enum Format {
        M3U("m3u8", "audio/x-mpegurl"),
        XSPF("xspf", "application/xspf+xml"),
        PLS("pls", "audio/x-scpls");

        public final String extension, mime;

        Format(String extension, String mime) {
            this.extension = extension;
            this.mime = mime;
        }
    }
}
