package dev.kadr;

import android.content.ContentResolver;
import android.net.Uri;

import java.io.*;
import java.net.*;

/** Reads playlist files of limited size from other apps or the network. */
final class RemoteText {
    private static final int TIMEOUT = 10_000, REDIRECTS = 5;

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
            return new Loaded(PlaylistReader.text(bytes(in)), "");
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
                        return new Loaded(PlaylistReader.text(bytes(in)), address);
                    }
                else throw new IOException("Status " + status);
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    private static byte[] bytes(InputStream in) throws IOException {
        return bytes(in, PlaylistReader.MAX_BYTES);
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
