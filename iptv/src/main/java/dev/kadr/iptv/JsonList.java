package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;

import java.io.*;
import java.util.*;

/**
 * Lists in Kadr's own JSON format, see docs/listenformate.md, and the lineup of an HDHomeRun
 * tuner, which looks almost the same.
 */
final class JsonList {
    private final ListFormats.Collector to;

    private JsonList(ListFormats.Collector to) {
        this.to = to;
    }

    static int read(InputStream in, ListFormats.Collector to) throws IOException {
        JsonList list = new JsonList(to);
        in.mark(8192);
        int first = in.read();
        while (first == 0xef || first == 0xbb || first == 0xbf || first >= 0 && first <= ' ')
            first = in.read();
        in.reset();
        boolean plain = first == '[';
        boolean found =
                Json.nested(
                        in,
                        plain ? List.of() : List.of("channels"),
                        (name, value) -> list.entry(value),
                        list::property);
        if (!found) throw new IptvException(Reason.WRONG_FORMAT);
        return 0;
    }

    private void property(String name, Object value) throws IOException {
        if (!name.equals("guide")) return;
        List<String> addresses = new ArrayList<>();
        for (Object each : value instanceof String ? List.of(value) : Json.entries(value))
            if (each instanceof String text) addresses.add(text);
        to.handler.header(Map.of("url-tvg", String.join(",", addresses)));
    }

    private void entry(Object value) throws IOException {
        Map<String, Object> entry = Json.object(value);
        String address = Json.text(entry, "address", "url", "URL");
        String locked = Json.text(entry, "DRM");
        if (address.isEmpty() || locked.equals("1") || locked.equals("true")) {
            to.skip();
            return;
        }
        Map<String, String> attributes = new HashMap<>();
        attributes.put("tvg-id", Json.text(entry, "id"));
        attributes.put("tvg-logo", Json.text(entry, "logo"));
        attributes.put("group-title", Json.text(entry, "group"));
        attributes.put("radio", Json.text(entry, "radio"));
        long number = Json.number(entry, "number", "GuideNumber");
        if (number > 0 && number < 100_000) attributes.put("tvg-chno", "" + number);
        Map<String, Object> catchup = Json.object(entry, "catchup");
        attributes.put("catchup", Json.text(catchup, "mode"));
        attributes.put("catchup-source", Json.text(catchup, "source"));
        attributes.put("catchup-days", Json.text(catchup, "days"));
        Map<String, String> headers = new LinkedHashMap<>();
        Json.object(entry, "headers")
                .forEach(
                        (name, text) -> {
                            if (name.matches("[A-Za-z0-9-]{1,64}") && text instanceof String line)
                                headers.put(name, Names.limit(Names.line(line), 2048));
                        });
        to.add(
                Json.text(entry, "name", "GuideName"),
                address,
                ListFormats.seconds(Json.text(entry, "duration")),
                attributes,
                headers);
    }
}
