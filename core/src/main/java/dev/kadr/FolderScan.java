package dev.kadr;

import java.util.List;

/**
 * What a folder contained when it was read.
 *
 * @param sides what lies beside the videos and says more about them
 * @param complete false if a subfolder could not be read, so that absent files prove nothing
 */
public record FolderScan(
        MediaFolder folder, List<Item> files, List<SideFile> sides, boolean complete) {
    public FolderScan(MediaFolder folder, List<Item> files, boolean complete) {
        this(folder, files, List.of(), complete);
    }

    /**
     * @param path subfolders above the file, separated by "/"
     */
    public record Item(String uri, String title, String path) {}

    public static FolderScan unavailable(MediaFolder folder) {
        return new FolderScan(
                new MediaFolder(folder.uri(), folder.name(), false), List.of(), false);
    }
}
