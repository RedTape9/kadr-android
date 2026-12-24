package dev.kadr;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.*;

/**
 * What is needed to reach a source or programme guide. Only stored encrypted.
 *
 * @param address web address of a list or server, or content:// address of a file
 * @param user empty unless the type needs it
 * @param headers to send with every request, such as User-Agent
 */
record IptvAccess(String address, String user, String password, Map<String, String> headers) {
    IptvAccess(String address) {
        this(address, "", "", Map.of());
    }

    @Override
    public String toString() {
        return "IptvAccess";
    }

    String write() {
        try {
            return new JSONObject()
                    .put("address", address)
                    .put("user", user)
                    .put("password", password)
                    .put("headers", new JSONObject(headers))
                    .toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException("Access is not writable");
        }
    }

    static IptvAccess read(String text) {
        try {
            JSONObject json = new JSONObject(text);
            Map<String, String> headers = new LinkedHashMap<>();
            JSONObject saved = json.getJSONObject("headers");
            for (Iterator<String> names = saved.keys(); names.hasNext(); ) {
                String name = names.next();
                headers.put(name, saved.getString(name));
            }
            return new IptvAccess(
                    json.getString("address"),
                    json.getString("user"),
                    json.getString("password"),
                    headers);
        } catch (JSONException damaged) {
            // The exception quotes its input.
            throw new IllegalStateException("Access is damaged");
        }
    }
}
