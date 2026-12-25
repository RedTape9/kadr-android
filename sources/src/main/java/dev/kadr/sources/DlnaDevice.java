package dev.kadr.sources;

import dev.kadr.iptv.Task;
import dev.kadr.iptv.XmlReader;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.net.URL;
import java.util.Map;

/**
 * What a media server says about itself.
 *
 * @param id stays the same when the device gets another address, or is empty
 * @param type of the service that lists folders
 * @param control address of that service
 */
public record DlnaDevice(String name, String id, String type, String control) {
    private static final String CONTENT = "urn:schemas-upnp-org:service:ContentDirectory:";
    private static final long LONGEST = 1 << 20;

    public static DlnaDevice describe(Web web, String address, Task task) throws SourceException {
        try (Web.Reply reply = web.send("GET", address, Map.of(), null, task)) {
            return parse(new XmlReader(Web.limited(reply.body(), LONGEST)), Web.url(address));
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    private static DlnaDevice parse(XmlReader xml, URL address) throws IOException {
        String name = "", id = "", base = "", type = "", control = "", text = "";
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
                        if (type.startsWith(CONTENT)) {
                            URL root = base.isEmpty() ? address : Web.url(base);
                            URL service = Web.url(new URL(root, control).toString());
                            if (!service.getHost().equalsIgnoreCase(address.getHost()))
                                throw new SourceException(Reason.WRONG_FORMAT);
                            return new DlnaDevice(name, id, type, service.toString());
                        }
                    }
                    default -> {}
                }
            }
        }
        throw new SourceException(Reason.WRONG_FORMAT);
    }
}
