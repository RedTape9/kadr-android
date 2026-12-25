package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.io.ByteArrayInputStream;
import java.util.*;

/** A file on a web server. */
public final class WebContent implements Content {
    private final Web web;
    private final String address;
    private final Map<String, String> headers;

    /**
     * @param headers may contain a login, which is only sent to this server
     */
    public WebContent(Web web, String address, Map<String, String> headers) {
        this.web = web;
        this.address = address;
        this.headers = headers;
    }

    public Part open(long from, Task task) throws SourceException {
        Map<String, String> sent = new HashMap<>(headers);
        // Also from the start, to learn whether the server can do it.
        sent.put("Range", "bytes=" + from + "-");
        Web.Reply reply = web.exchange("GET", address, sent, null, task);
        String known = reply.header("content-range");
        if (reply.status() == 416 && from > 0 && known.startsWith("bytes */")) {
            reply.close();
            long end = number(known.substring(8));
            return new Part(new ByteArrayInputStream(new byte[0]), from, end, "", version(reply));
        }
        if (reply.status() == 416 && from == 0) {
            // An empty file has no first byte.
            reply.close();
            sent.remove("Range");
            reply = web.exchange("GET", address, sent, null, task);
        }
        if (reply.status() / 100 != 2) {
            reply.close();
            throw SourceException.status(reply.status());
        }
        long start = 0, size = reply.length();
        if (reply.status() == 206) {
            // bytes 100-199/1000
            String[] range = reply.header("content-range").replaceFirst("(?i)bytes\\s*", "").split("[-/]");
            start = range.length == 3 ? number(range[0]) : from;
            size = range.length == 3 ? number(range[2]) : -1;
        }
        if (start < 0 || start > from) {
            reply.close();
            throw new SourceException(SourceException.Reason.WRONG_FORMAT);
        }
        return new Part(reply.body(), start, size, reply.header("content-type"), version(reply));
    }

    private static String version(Web.Reply reply) {
        String tag = reply.header("etag");
        return tag.isEmpty() ? reply.header("last-modified") : tag;
    }

    private static long number(String text) {
        return text.trim().matches("\\d{1,18}") ? Long.parseLong(text.trim()) : -1;
    }

    @Override
    public String toString() {
        return "WebContent";
    }
}
