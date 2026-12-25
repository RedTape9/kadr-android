package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.util.*;

/**
 * Signs in to a portal and keeps the session. Portals forget sessions after a while; then the next
 * request signs in again. Can be used from any thread.
 */
public final class StalkerSession {
    interface Reader<T> {
        T read(InputStream in) throws IOException;
    }

    private static final long LIMIT = 256L << 20;
    private static final long DOCUMENT = 16L << 20;

    /** Portals only talk to clients that look like the browser of a set-top box. */
    private static final String BROWSER =
            "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200"
                    + " stbapp ver: 2 rev: 250 Safari/533.3";

    private final Http http;
    private final StalkerAccess access;
    private final Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private String address;
    private String token;

    /**
     * @param own headers the user has set for this source
     */
    public StalkerSession(Http http, StalkerAccess access, Map<String, String> own) {
        this.http = http;
        this.access = access;
        headers.put("User-Agent", BROWSER);
        headers.put("X-User-Agent", "Model: MAG250; Link: WiFi");
        headers.put("Referer", access.root() + "/c/");
        headers.putAll(own);
        headers.put(
                "Cookie",
                "mac="
                        + AddressMask.encode(access.mac())
                        + "; stb_lang=en; timezone="
                        + AddressMask.encode(ZoneId.systemDefault().getId()));
    }

    StalkerAccess access() {
        return access;
    }

    /** The profile of the user, which also makes a new token valid. */
    synchronized Map<String, Object> signIn(Task task) throws IOException {
        IptvException first = null;
        for (String each : address == null ? access.interfaces() : List.of(address)) {
            try {
                Object js =
                        fetch(each, null, "stb", "handshake&token=", DOCUMENT, task, Json::read);
                String found = Json.text(Json.object(js, "js"), "token");
                if (found.isEmpty()) throw new IptvException(Reason.UNAUTHORIZED);
                address = each;
                token = found;
                Object profile =
                        fetch(each, token, "stb", "get_profile", DOCUMENT, task, Json::read);
                return Json.object(profile, "js");
            } catch (IptvException failure) {
                task.check();
                boolean silent =
                        failure.reason() == Reason.UNREACHABLE || failure.reason() == Reason.TIMEOUT;
                if (silent) throw failure;
                if (first == null) first = failure;
            }
        }
        address = null;
        token = null;
        throw first;
    }

    /** The answer as a map, list or text. */
    Object ask(String type, String action, Task task) throws IOException {
        return request(type, action, DOCUMENT, task, Json::read);
    }

    /**
     * @param action with further parameters
     */
    <T> T request(String type, String action, Task task, Reader<T> reader) throws IOException {
        return request(type, action, LIMIT, task, reader);
    }

    private <T> T request(String type, String action, long limit, Task task, Reader<T> reader)
            throws IOException {
        String used = token(task, null);
        try {
            return fetch(address(), used, type, action, limit, task, reader);
        } catch (IptvException failure) {
            // Without a valid session portals answer with plain text or an error.
            boolean refused =
                    failure.reason() == Reason.WRONG_FORMAT
                            || failure.reason() == Reason.UNAUTHORIZED;
            if (!refused) throw failure;
        }
        used = token(task, used);
        return fetch(address(), used, type, action, limit, task, reader);
    }

    private synchronized String address() {
        return address;
    }

    /**
     * @param refused token that did not work, or null; another thread may have a new one already
     */
    private synchronized String token(Task task, String refused) throws IOException {
        if (token == null || token.equals(refused)) signIn(task);
        return token;
    }

    private <T> T fetch(
            String place,
            String token,
            String type,
            String action,
            long limit,
            Task task,
            Reader<T> reader)
            throws IOException {
        Map<String, String> sent = new HashMap<>(headers);
        if (token != null) sent.put("Authorization", "Bearer " + token);
        String query = "?type=" + type + "&action=" + action + "&JsHttpRequest=1-xml";
        try (InputStream in =
                Unpacked.open(http.content(place + query, sent, limit), limit, task)) {
            return reader.read(in);
        }
    }
}
