package dev.kadr;

import java.util.List;

/**
 * What a folder contained when it was read.
 *
 * @param complete false if a subfolder could not be read, so that absent files prove nothing
 */
public record FolderScan(MediaFolder folder, List<Item> files, boolean complete) {
    /**
     * @param path subfolders above the file, separated by "/"
     */
    public record Item(String uri, String title, String path) {}

    public static FolderScan unavailable(MediaFolder folder) {
        return new FolderScan(
                new MediaFolder(folder.uri(), folder.name(), false), List.of(), false);
    }
}
