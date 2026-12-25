package dev.kadr;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import dev.kadr.iptv.Task;
import dev.kadr.sources.*;
import dev.kadr.sources.SourceException.Reason;

import java.io.*;
import java.util.*;

/**
 * What a television gets to see of a video: its bytes, but neither its address nor a login.
 *
 * @param type of the video, or empty if it is none that could be sent as it is
 */
record TvContent(Content content, String name, String type) {
    /** Blocks. */
    static TvContent of(Context context, String address, MediaOptions options, Task task)
            throws SourceException {
        if (address.startsWith("content://")) return file(context, Uri.parse(address));
        boolean web = address.startsWith("http://") || address.startsWith("https://");
        // Going around the proxy would tell the server who is watching.
        if (!web || !options.proxy().isEmpty()) throw new SourceException(Reason.WRONG_FORMAT);
        Map<String, String> headers = new HashMap<>();
        if (!options.userAgent().isEmpty()) headers.put("User-Agent", options.userAgent());
        if (!options.referer().isEmpty()) headers.put("Referer", options.referer());
        Location location = Location.file(new Web(), address, headers);
        try (Content.Part part = location.content().open(0, task)) {
            return new TvContent(
                    location.content(),
                    location.name(),
                    VideoTypes.of(part.type(), location.name()));
        }
    }

    private static TvContent file(Context context, Uri uri) {
        String type = context.getContentResolver().getType(uri), name = "";
        String[] columns = {OpenableColumns.DISPLAY_NAME};
        try (Cursor c = context.getContentResolver().query(uri, columns, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
        } catch (RuntimeException unknown) {
            // Then the type has to be enough.
        }
        Content content = (from, task) -> open(context, uri, from);
        return new TvContent(content, name, VideoTypes.of(type == null ? "" : type, name));
    }

    private static Content.Part open(Context context, Uri uri, long from) throws SourceException {
        try {
            ParcelFileDescriptor file = context.getContentResolver().openFileDescriptor(uri, "r");
            if (file == null) throw new SourceException(Reason.NOT_FOUND);
            FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(file);
            in.getChannel().position(from);
            return new Content.Part(in, from, in.getChannel().size(), "", "");
        } catch (SourceException known) {
            throw known;
        } catch (IOException | RuntimeException unreadable) {
            throw new SourceException(Reason.NOT_FOUND);
        }
    }
}
