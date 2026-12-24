package dev.kadr;

/**
 * What is known about a video besides its playback.
 *
 * @param added when it entered the library, in milliseconds; 0 if that was never recorded
 * @param folder address of the folder it was found in; empty if it was picked itself
 * @param path subfolders between that folder and the file, separated by "/"
 * @param width in pixels; 0 until examined, {@link #UNREADABLE} if that failed
 * @param missing whether it was gone at the last check
 * @param watched whether it was played to the end
 */
public record MediaFile(
        long added,
        String folder,
        String path,
        int width,
        int height,
        boolean missing,
        boolean watched) {
    public static final int UNREADABLE = -1;
    public static final MediaFile UNKNOWN = new MediaFile(0, "", "", 0, 0, false, false);

    MediaFile withAdded(long time) {
        return new MediaFile(time, folder, path, width, height, missing, watched);
    }

    MediaFile withPlace(String folder, String path) {
        return new MediaFile(added, folder, path, width, height, missing, watched);
    }

    MediaFile withSize(int width, int height) {
        return new MediaFile(added, folder, path, width, height, missing, watched);
    }

    MediaFile withMissing(boolean missing) {
        return new MediaFile(added, folder, path, width, height, missing, watched);
    }

    MediaFile withWatched(boolean watched) {
        return new MediaFile(added, folder, path, width, height, missing, watched);
    }
}
