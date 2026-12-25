package dev.kadr;

import android.content.Context;
import android.database.Cursor;
import android.media.*;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.IOException;

/**
 * What Android knows about a file and engines do not tell. Unknown numbers are 0, unknown texts
 * empty. Reading blocks.
 */
record VideoDetails(String mime, long size, long bitrate, String colour) {
    static final VideoDetails UNKNOWN = new VideoDetails("", 0, 0, "");

    static VideoDetails read(Context context, String uri) {
        if (!uri.startsWith("content://")) return UNKNOWN;
        Uri file = Uri.parse(uri);
        String mime = "";
        long bitrate = 0;
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(context, file);
            String type = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE);
            String rate = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE);
            if (type != null) mime = type;
            if (rate != null) bitrate = Long.parseLong(rate);
        } catch (RuntimeException unknownFormat) {
            // The engine may still play it.
        } finally {
            close(reader);
        }
        return new VideoDetails(mime, size(context, file), bitrate, colour(context, file));
    }

    private static void close(MediaMetadataRetriever reader) {
        try {
            reader.release();
        } catch (IOException | RuntimeException ignored) {
            // Nothing is read from it any more.
        }
    }

    private static long size(Context context, Uri file) {
        String[] columns = {OpenableColumns.SIZE};
        try (Cursor c = context.getContentResolver().query(file, columns, null, null, null)) {
            return c != null && c.moveToFirst() ? c.getLong(0) : 0;
        } catch (RuntimeException unavailable) {
            return 0;
        }
    }

    private static String colour(Context context, Uri file) {
        MediaExtractor reader = new MediaExtractor();
        try {
            reader.setDataSource(context, file, null);
            for (int i = 0; i < reader.getTrackCount(); i++) {
                MediaFormat format = reader.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/"))
                    return MediaFormats.colour(
                            number(format, MediaFormat.KEY_COLOR_STANDARD),
                            number(format, MediaFormat.KEY_COLOR_TRANSFER),
                            number(format, MediaFormat.KEY_COLOR_RANGE));
            }
        } catch (IOException | RuntimeException unknownFormat) {
            // See above.
        } finally {
            reader.release();
        }
        return "";
    }

    private static int number(MediaFormat format, String key) {
        return format.containsKey(key) ? format.getInteger(key) : 0;
    }
}
