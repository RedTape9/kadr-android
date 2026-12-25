package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;
import dev.kadr.iptv.XmlReader.Event;

import java.io.IOException;
import java.util.*;

/** Lists in the formats XSPF and ASX. */
final class XmlList {
    private static final int LONGEST = 1 << 14;
    private final XmlReader xml;
    private final ListFormats.Collector to;
    private final Map<String, String> fields = new HashMap<>();

    XmlList(XmlReader xml, ListFormats.Collector to) {
        this.xml = xml;
        this.to = to;
    }

    int read() throws IOException {
        Event event = xml.next();
        while (event == Event.TEXT) event = xml.next();
        String root = event == Event.START ? name() : "";
        if (!root.equals("playlist") && !root.equals("asx"))
            throw new IptvException(Reason.WRONG_FORMAT);
        String entry = root.equals("asx") ? "entry" : "track";
        for (event = xml.next(); event != Event.EOF; event = xml.next()) {
            if (event == Event.END && name().equals(root)) return 0;
            if (event != Event.START || !name().equals(entry)) continue;
            children(entry);
            // The length of XSPF is in milliseconds.
            double length = ListFormats.seconds(field("duration")) / 1000;
            to.add(
                    field("title"),
                    field(root.equals("asx") ? "ref" : "location"),
                    length > 0 ? length : -1,
                    Map.of("group-title", field("album"), "tvg-logo", field("image")),
                    Map.of());
        }
        throw new IptvException(Reason.DAMAGED);
    }

    private String field(String name) {
        return fields.getOrDefault(name, "");
    }

    /** ASX does not care about case, and XSPF may have a prefix. */
    private String name() {
        String name = xml.name().toLowerCase(Locale.ROOT);
        return name.substring(name.indexOf(':') + 1);
    }

    /** Keeps the first text of each child, or the address it refers to. */
    private void children(String entry) throws IOException {
        fields.clear();
        String child = "";
        StringBuilder text = new StringBuilder();
        while (true)
            switch (xml.next()) {
                case EOF -> throw new IptvException(Reason.DAMAGED);
                case START -> {
                    child = name();
                    text.setLength(0);
                    for (String each : new String[] {"href", "HREF", "Href"})
                        text.append(xml.attribute(each));
                }
                case TEXT -> {
                    if (text.length() < LONGEST) text.append(xml.text());
                }
                case END -> {
                    if (name().equals(entry)) return;
                    if (name().equals(child)) fields.putIfAbsent(child, text.toString().trim());
                    child = "";
                }
            }
    }
}
