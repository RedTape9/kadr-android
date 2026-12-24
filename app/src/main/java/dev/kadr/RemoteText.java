package dev.kadr;

import android.content.ContentResolver;
import android.net.Uri;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Reads playlist files of limited size from other apps or the network. */
final class RemoteText {
    private static final int TIMEOUT = 10_000, REDIRECTS = 5, HEAD = 1 << 16;

    /**
     * @param address where the text finally came from; empty for a file
     */
    record Loaded(String text, String address) {}

    private RemoteText() {}

    /** Blocks. Messages of its exceptions contain no address. */
    static Loaded read(ContentResolver resolver, Uri uri) throws IOException {
        if (!"content".equals(uri.getScheme())) return fetch(uri.toString());
        try (InputStream in = resolver.openInputStream(uri)) {
            if (in == null) throw new IOException("No content");
            return new Loaded(text(in), "");
        } catch (RuntimeException denied) {
            throw new IOException("Not readable");
        }
    }

    /** Follows redirects itself, because they must stay within HTTP. */
    private static Loaded fetch(String address) throws IOException {
        for (int i = 0; i < REDIRECTS; i++) {
            if (!Library.stream(address) || !address.regionMatches(true, 0, "http", 0, 4))
                throw new IOException("Not an HTTP address");
            HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
            try {
                connection.setConnectTimeout(TIMEOUT);
                connection.setReadTimeout(TIMEOUT);
                connection.setInstanceFollowRedirects(false);
                int status = connection.getResponseCode();
                String target = connection.getHeaderField("Location");
                if (status >= 300 && status < 400 && target != null)
                    address = new URL(new URL(address), target).toString();
                else if (status == HttpURLConnection.HTTP_OK)
                    try (InputStream in = connection.getInputStream()) {
                        return new Loaded(text(in), address);
                    }
                else throw new IOException("Status " + status);
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    /** Only the start of streams and channel lists, which others will load; those can be huge. */
    private static String text(InputStream in) throws IOException {
        PushbackInputStream whole = new PushbackInputStream(in, HEAD);
        byte[] head = new byte[HEAD];
        int length = 0;
        for (int count; length < HEAD && (count = whole.read(head, length, HEAD - length)) != -1; )
            length += count;
        // The cut may go through a character, which does not matter for telling the kind.
        String start = new String(head, 0, length, StandardCharsets.UTF_8);
        PlaylistReader.Kind kind = PlaylistReader.kind(start);
        if (kind == PlaylistReader.Kind.HLS || kind == PlaylistReader.Kind.CHANNELS) return start;
        whole.unread(head, 0, length);
        return PlaylistReader.text(bytes(whole, PlaylistReader.MAX_BYTES));
    }

    static byte[] bytes(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        for (int count; (count = in.read(buffer)) != -1; ) {
            out.write(buffer, 0, count);
            if (out.size() > limit) throw new IOException("Too large");
        }
        return out.toByteArray();
    }
}
