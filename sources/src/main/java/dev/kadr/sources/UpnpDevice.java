package dev.kadr.sources;

import dev.kadr.iptv.Task;
import dev.kadr.iptv.XmlReader;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.net.URL;
import java.util.*;

/**
 * What a device says about itself.
 *
 * @param id stays the same when the device gets another address, or is empty
 * @param services control addresses by type; only those on the device itself
 */
record UpnpDevice(String name, String id, Map<String, String> services) {
    private static final long LONGEST = 1 << 20;
    private static final int NAME = 100;

    static UpnpDevice describe(Web web, String address, Task task) throws SourceException {
        try (Web.Reply reply = web.send("GET", address, Map.of(), null, task)) {
            return parse(new XmlReader(Web.limited(reply.body(), LONGEST)), Web.url(address));
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    /** The first type that starts like this, whatever its version. */
    String type(String prefix) throws SourceException {
        for (String type : services.keySet()) if (type.startsWith(prefix)) return type;
        throw new SourceException(Reason.WRONG_FORMAT);
    }

    private static UpnpDevice parse(XmlReader xml, URL address) throws IOException {
        String name = "", id = "", base = "", type = "", control = "", text = "";
        Map<String, String> controls = new LinkedHashMap<>();
        for (var event = xml.next(); event != XmlReader.Event.EOF; event = xml.next()) {
            if (event == XmlReader.Event.TEXT) text += xml.text();
            else if (event == XmlReader.Event.START) text = "";
            else {
                String value = text.trim();
                text = "";
                switch (xml.name()) {
                    case "friendlyName" -> name = name.isEmpty() ? value : name;
                    case "UDN" -> id = id.isEmpty() ? value : id;
                    case "URLBase" -> base = value;
                    case "serviceType" -> type = value;
                    case "controlURL" -> control = value;
                    case "service" -> {
                        controls.putIfAbsent(type, control);
                        type = control = "";
                    }
                    default -> {}
                }
            }
        }
        URL root = base.isEmpty() ? address : Web.url(base);
        Map<String, String> services = new LinkedHashMap<>();
        for (var each : controls.entrySet())
            try {
                URL service = Web.url(new URL(root, each.getValue()).toString());
                // Otherwise any device could make the app call servers elsewhere.
                if (service.getHost().equalsIgnoreCase(address.getHost()))
                    services.put(each.getKey(), service.toString());
            } catch (IOException unusable) {
                // The others may be fine.
            }
        String shown = name.length() > NAME ? name.substring(0, NAME) : name;
        return new UpnpDevice(shown, id, services);
    }
}
