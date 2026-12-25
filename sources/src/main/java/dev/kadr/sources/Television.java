package dev.kadr.sources;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.regex.*;

/**
 * A device in the network that plays videos on request: a DLNA renderer. It fetches them by itself
 * from a {@link Relay}. All methods block.
 */
public final class Television {
    public static final String TARGET = "urn:schemas-upnp-org:device:MediaRenderer:1";
    private static final String SERVICE = "urn:schemas-upnp-org:service:";
    private static final Pattern TIME = Pattern.compile("(\\d{1,4}):(\\d{1,2}):(\\d{1,2})(?:\\..*)?");
    private static final int HTTP = 80;

    public enum State {
        LOADING,
        PLAYING,
        PAUSED,
        STOPPED
    }

    /**
     * @param duration in milliseconds, or 0 if unknown
     */
    public record Status(State state, long position, long duration) {}

    private final Web web;
    private final UpnpDevice device;
    private final String host;
    private final String transport, rendering, connections;

    private Television(Web web, String address, UpnpDevice device) throws SourceException {
        this.web = web;
        this.device = device;
        host = Web.url(address).getHost();
        transport = device.type(SERVICE + "AVTransport:");
        rendering = optional("RenderingControl:");
        connections = optional("ConnectionManager:");
    }

    private String optional(String service) {
        try {
            return device.type(SERVICE + service);
        } catch (SourceException missing) {
            return null;
        }
    }

    /** Fails if the device cannot be told to play something. */
    public static Television connect(Web web, String address, Task task) throws SourceException {
        return new Television(web, address, UpnpDevice.describe(web, address, task));
    }

    public String name() {
        return device.name().isEmpty() ? host : device.name();
    }

    public String id() {
        return device.id().isEmpty() ? host : device.id();
    }

    /** A relay only this device can use. */
    public Relay relay() throws SourceException {
        try (DatagramSocket route = new DatagramSocket()) {
            InetAddress there = InetAddress.getByName(host);
            // Sends nothing, but finds out which of our addresses the device can reach.
            route.connect(there, HTTP);
            return new Relay(route.getLocalAddress(), there);
        } catch (IOException | RuntimeException offline) {
            throw new SourceException(Reason.UNREACHABLE);
        }
    }

    private Soap.Answer call(String type, String action, Task task, String... values)
            throws SourceException {
        Map<String, String> all = new LinkedHashMap<>();
        all.put("InstanceID", "0");
        for (int i = 0; i < values.length; i += 2) all.put(values[i], values[i + 1]);
        return checked(Soap.call(web, device.services().get(type), type, action, all, task));
    }

    private static Soap.Answer checked(Soap.Answer answer) throws SourceException {
        // Illegal type, wrong format, unsupported combination
        boolean format = answer.error() == 714 || answer.error() == 703 || answer.error() == 704;
        if (format) throw new SourceException(Reason.WRONG_FORMAT);
        if (answer.error() != 0) throw new SourceException(Reason.UNSUPPORTED);
        if (answer.status() != 200) throw SourceException.status(answer.status());
        return answer;
    }

    /** Types of videos the device says it plays; empty if it does not tell. */
    private Set<String> accepted(Task task) throws SourceException {
        Set<String> result = new HashSet<>();
        if (connections == null) return result;
        Soap.Answer answer =
                Soap.call(
                        web,
                        device.services().get(connections),
                        connections,
                        "GetProtocolInfo",
                        Map.of(),
                        task);
        if (answer.status() != 200) return result;
        for (String protocol : answer.value("Sink").split(",")) {
            String[] parts = protocol.trim().split(":");
            if (parts.length > 2 && parts[0].equals("http-get"))
                result.add(parts[2].toLowerCase(Locale.ROOT));
        }
        return result;
    }

    /**
     * The name the device has for a format.
     *
     * @throws SourceException with {@link Reason#WRONG_FORMAT} if it does not play it
     */
    public String type(String type, Task task) throws SourceException {
        String known = type.isEmpty() ? null : VideoTypes.choose(type, accepted(task));
        if (known == null) throw new SourceException(Reason.WRONG_FORMAT);
        return known;
    }

    /** Opens and plays a video. It only loads after this returns. */
    public void open(String address, String type, String title, Task task) throws SourceException {
        String didl =
                "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\""
                        + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\""
                        + " xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">"
                        + "<item id=\"0\" parentID=\"-1\" restricted=\"1\"><dc:title>"
                        + Soap.escape(title)
                        + "</dc:title><upnp:class>object.item.videoItem</upnp:class>"
                        + "<res protocolInfo=\"http-get:*:"
                        + Soap.escape(type)
                        + ":"
                        + Relay.FEATURES
                        + "\">"
                        + Soap.escape(address)
                        + "</res></item></DIDL-Lite>";
        call(transport, "SetAVTransportURI", task, "CurrentURI", address, "CurrentURIMetaData", didl);
        play(task);
    }

    public void play(Task task) throws SourceException {
        call(transport, "Play", task, "Speed", "1");
    }

    public void pause(Task task) throws SourceException {
        call(transport, "Pause", task);
    }

    public void stop(Task task) throws SourceException {
        call(transport, "Stop", task);
    }

    public void seek(long position, Task task) throws SourceException {
        long seconds = Math.max(0, position) / 1000;
        String time =
                String.format(
                        Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
        call(transport, "Seek", task, "Unit", "REL_TIME", "Target", time);
    }

    public Status status(Task task) throws SourceException {
        State state =
                switch (call(transport, "GetTransportInfo", task).value("CurrentTransportState")) {
                    case "PLAYING" -> State.PLAYING;
                    case "PAUSED_PLAYBACK" -> State.PAUSED;
                    case "TRANSITIONING" -> State.LOADING;
                    default -> State.STOPPED;
                };
        Soap.Answer place = call(transport, "GetPositionInfo", task);
        return new Status(state, time(place.value("RelTime")), time(place.value("TrackDuration")));
    }

    private static long time(String text) {
        Matcher parts = TIME.matcher(text.trim());
        if (!parts.matches()) return 0;
        long hours = Long.parseLong(parts.group(1)), minutes = Long.parseLong(parts.group(2));
        return (hours * 3600 + minutes * 60 + Long.parseLong(parts.group(3))) * 1000;
    }

    /** In percent, or -1 if the device does not tell. */
    public int volume(Task task) throws SourceException {
        if (rendering == null) return -1;
        String level = call(rendering, "GetVolume", task, "Channel", "Master").value("CurrentVolume");
        return level.matches("\\d{1,3}") ? Math.min(100, Integer.parseInt(level)) : -1;
    }

    public void volume(int percent, Task task) throws SourceException {
        if (rendering == null) throw new SourceException(Reason.UNSUPPORTED);
        String level = "" + Math.max(0, Math.min(100, percent));
        call(rendering, "SetVolume", task, "Channel", "Master", "DesiredVolume", level);
    }
}
