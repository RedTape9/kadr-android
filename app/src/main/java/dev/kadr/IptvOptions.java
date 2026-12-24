package dev.kadr;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * The user's settings for one source.
 *
 * @param refreshHours time between automatic updates, or 0 for none
 * @param timeout in seconds without an answer until the server is given up
 * @param connections allowed at the same time, or 0 to believe the provider
 * @param buffer for playback in milliseconds, or 0 for the general setting
 * @param udpxy address such as http://192.168.1.1:4022 that passes on multicast, or empty
 * @param proxy such as host:8080, or empty
 * @param merge whether channels that only differ in quality become one
 */
record IptvOptions(
        int refreshHours,
        boolean wifiOnly,
        int timeout,
        int connections,
        int buffer,
        String udpxy,
        String proxy,
        boolean merge) {
    static final IptvOptions DEFAULT = new IptvOptions(24, false, 30, 0, 0, "", "", false);
    private static final long HOUR = 3_600_000;

    /**
     * @param attempted time of the last update, successful or not
     */
    boolean due(long attempted, long now) {
        // A clock that was set back must not stop updates for good.
        return refreshHours > 0 && (now - attempted >= refreshHours * HOUR || attempted > now);
    }

    IptvOptions through(String udpxy, String proxy) {
        return new IptvOptions(
                refreshHours, wifiOnly, timeout, connections, buffer, udpxy, proxy, merge);
    }

    String write() {
        try {
            return new JSONObject()
                    .put("refresh", refreshHours)
                    .put("wifi", wifiOnly)
                    .put("timeout", timeout)
                    .put("connections", connections)
                    .put("buffer", buffer)
                    .put("udpxy", udpxy)
                    .put("proxy", proxy)
                    .put("merge", merge)
                    .toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static IptvOptions read(String text) {
        JSONObject json;
        try {
            json = new JSONObject(text);
        } catch (JSONException damaged) {
            return DEFAULT;
        }
        return new IptvOptions(
                json.optInt("refresh", DEFAULT.refreshHours),
                json.optBoolean("wifi", DEFAULT.wifiOnly),
                Math.max(5, Math.min(300, json.optInt("timeout", DEFAULT.timeout))),
                Math.max(0, json.optInt("connections")),
                Math.max(0, json.optInt("buffer")),
                json.optString("udpxy"),
                json.optString("proxy"),
                json.optBoolean("merge"));
    }
}
