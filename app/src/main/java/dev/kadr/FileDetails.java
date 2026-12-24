package dev.kadr;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

/** Length and resolution as read from the file. */
record FileDetails(int width, int height, long length) {
    private static final FileDetails UNREADABLE =
            new FileDetails(MediaFile.UNREADABLE, MediaFile.UNREADABLE, 0);

    /** Blocks. */
    static FileDetails read(Context context, Uri uri) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, uri);
            int width = (int) number(reader, MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
            int height = (int) number(reader, MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            long length = number(reader, MediaMetadataRetriever.METADATA_KEY_DURATION);
            return width > 0 && height > 0
                    ? new FileDetails(width, height, length)
                    : new FileDetails(MediaFile.UNREADABLE, MediaFile.UNREADABLE, length);
        } catch (RuntimeException unknownFormat) {
            return UNREADABLE;
        } finally {
            close(reader);
        }
    }

    private static long number(MediaMetadataRetriever reader, int key) {
        String value = reader.extractMetadata(key);
        try {
            return value == null ? 0 : Long.parseLong(value);
        } catch (NumberFormatException damaged) {
            return 0;
        }
    }

    static void close(MediaMetadataRetriever reader) {
        try {
            reader.release();
        } catch (Exception alreadyClosed) {
            /* Nothing to do. */
        }
    }
}
