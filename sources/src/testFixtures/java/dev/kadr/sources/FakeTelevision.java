package dev.kadr.sources;

import java.net.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.*;

/** A DLNA renderer that fetches the start of what it is told to play. */
public final class FakeTelevision implements AutoCloseable {
    public final FileServer server;
    public final List<String> actions = new CopyOnWriteArrayList<>();
    public final String address;
    public volatile String sink = "http-get:*:video/mp4:*,http-get:*:video/x-mkv:DLNA.ORG_PN=MKV";
    public volatile String state = "NO_MEDIA_PRESENT", uri = "", metadata = "";
    public volatile String type = "", features = "";
    public volatile byte[] fetched = {};
    public volatile int position, duration = 7200, volume = 30;
    /** Error number for the next address. */
    public volatile int refuses;
    public volatile boolean silent;

    public FakeTelevision() throws java.io.IOException {
        server = new FileServer();
        server.handler = this::answer;
        address = server.root + "/tv.xml";
    }

    private static String service(String name) {
        return "<service><serviceType>urn:schemas-upnp-org:service:" + name
                + ":1</serviceType><controlURL>/" + name + "</controlURL></service>";
    }

    private FileServer.Answer answer(FileServer.Request request) {
        if (silent) return FileServer.Answer.text(503, "off");
        if (request.path().equals("/tv.xml"))
            return FileServer.Answer.text(
                    200,
                    "<root><device><friendlyName>TV &lt;Wohnzimmer&gt;</friendlyName><UDN>uuid:tv</UDN><serviceList>"
                            + service("RenderingControl") + service("ConnectionManager") + service("AVTransport")
                            + "</serviceList></device></root>");
        String action = request.header("SOAPACTION").replaceAll(".*#|\"", "");
        String body = request.body();
        if (!action.startsWith("Get")) actions.add(action + note(action, body));
        return switch (action) {
            case "GetProtocolInfo" -> reply(action, "<Source></Source><Sink>" + sink + "</Sink>");
            case "SetAVTransportURI" -> {
                if (refuses != 0)
                    yield FileServer.Answer.text(500, "<s:Fault><errorCode>" + refuses + "</errorCode></s:Fault>");
                uri = plain(value(body, "CurrentURI"));
                metadata = plain(value(body, "CurrentURIMetaData"));
                position = 0;
                state = "STOPPED";
                yield reply(action, "");
            }
            case "Play" -> {
                fetch();
                state = "PLAYING";
                yield reply(action, "");
            }
            case "Pause" -> {
                state = "PAUSED_PLAYBACK";
                yield reply(action, "");
            }
            case "Stop" -> {
                state = "STOPPED";
                yield reply(action, "");
            }
            case "Seek" -> {
                String[] time = value(body, "Target").split(":");
                position = Integer.parseInt(time[0]) * 3600 + Integer.parseInt(time[1]) * 60 + Integer.parseInt(time[2]);
                yield reply(action, "");
            }
            case "GetTransportInfo" ->
                    reply(action, "<CurrentTransportState>" + state + "</CurrentTransportState>");
            case "GetPositionInfo" ->
                    reply(action, "<TrackDuration>" + time(duration) + "</TrackDuration><RelTime>" + time(position) + "</RelTime>");
            case "GetVolume" -> reply(action, "<CurrentVolume>" + volume + "</CurrentVolume>");
            case "SetVolume" -> {
                volume = Integer.parseInt(value(body, "DesiredVolume"));
                yield reply(action, "");
            }
            default -> FileServer.Answer.text(500, "<errorCode>401</errorCode>");
        };
    }

    private static String note(String action, String body) {
        return action.equals("Seek") ? " " + value(body, "Target") : "";
    }

    private void fetch() {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(uri).openConnection();
            connection.setRequestProperty("Range", "bytes=0-");
            type = connection.getContentType();
            features = connection.getHeaderField("contentFeatures.dlna.org");
            fetched = connection.getInputStream().readNBytes(100_000);
            connection.disconnect();
        } catch (java.io.IOException | RuntimeException failure) {
            fetched = new byte[0];
        }
    }

    private static String time(int seconds) {
        return String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60);
    }

    private static String value(String body, String name) {
        Matcher found = Pattern.compile("<" + name + ">(.*)</" + name + ">", Pattern.DOTALL).matcher(body);
        return found.find() ? found.group(1) : "";
    }

    private static String plain(String text) {
        return text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }

    private static FileServer.Answer reply(String action, String values) {
        return FileServer.Answer.text(
                200,
                "<s:Envelope><s:Body><u:" + action + "Response>" + values + "</u:" + action + "Response></s:Body></s:Envelope>");
    }

    public void close() {
        server.close();
    }
}
