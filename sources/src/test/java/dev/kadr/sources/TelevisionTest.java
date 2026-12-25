package dev.kadr.sources;

import static dev.kadr.sources.Reasons.*;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;
import dev.kadr.iptv.XmlReader;
import dev.kadr.sources.SourceException.Reason;

import org.junit.*;

import java.io.*;
import java.net.*;
import java.util.*;

public class TelevisionTest {
    private final Web web = new Web(2000, 2000);
    private final Task task = new Task();
    private final byte[] film = sample(200_000);
    private FileServer server;
    private FakeTelevision tv;

    @Before
    public void start() throws Exception {
        server = new FileServer();
        server.files.put("/film", film);
        tv = new FakeTelevision();
    }

    @After
    public void stop() {
        server.close();
        tv.close();
    }

    private Television connect() throws Exception {
        return Television.connect(web, tv.address, task);
    }

    @Test
    public void playsPausesSeeksAndStops() throws Exception {
        Television television = connect();
        assertEquals("TV <Wohnzimmer>", television.name());
        assertEquals("uuid:tv", television.id());
        Relay relay = television.relay();
        String type = television.type("video/x-matroska", task);
        assertEquals("As the device calls it", "video/x-mkv", type);
        Content content = new WebContent(web, server.root + "/film", Map.of());
        String title = "Tom & \"Jerry\" <3 \u0001'";
        television.open(relay.publish(new TypedContent(content, type), "Tom & Jerry.mkv"), type, title, task);
        assertArrayEquals(Arrays.copyOf(film, 100_000), tv.fetched);
        assertEquals("video/x-mkv", tv.type);
        assertTrue(tv.features, tv.features.contains("DLNA.ORG_OP=01"));
        assertEquals("Tom & \"Jerry\" <3 '", title(tv.metadata));
        assertTrue(tv.uri, tv.metadata.contains(Soap.escape(tv.uri)));
        television.seek(3_723_900, task);
        assertEquals(
                new Television.Status(Television.State.PLAYING, 3_723_000, 7_200_000),
                television.status(task));
        television.pause(task);
        assertEquals(Television.State.PAUSED, television.status(task).state());
        assertEquals(30, television.volume(task));
        television.volume(140, task);
        assertEquals(100, tv.volume);
        television.stop(task);
        assertEquals(Television.State.STOPPED, television.status(task).state());
        assertEquals(
                List.of("SetAVTransportURI", "Play", "Seek 01:02:03", "Pause", "SetVolume", "Stop"),
                tv.actions);
        relay.close();
        assertThrows(IOException.class, () -> new URL(tv.uri).openStream());
    }

    /** Reads it the way a strict device does. */
    private static String title(String didl) throws IOException {
        XmlReader xml = new XmlReader(new ByteArrayInputStream(didl.getBytes("UTF-8")));
        String text = "", title = null;
        for (var event = xml.next(); event != XmlReader.Event.EOF; event = xml.next())
            if (event == XmlReader.Event.START) text = "";
            else if (event == XmlReader.Event.TEXT) text += xml.text();
            else if (xml.name().endsWith("title")) title = text;
        return title;
    }

    @Test
    public void refusesWhatTheDeviceDoesNotPlay() throws Exception {
        Television television = connect();
        fails(Reason.WRONG_FORMAT, () -> television.type("video/x-flv", task));
        fails(Reason.WRONG_FORMAT, () -> television.type("", task));
        tv.sink = "";
        assertEquals("Nobody knows", "video/x-flv", television.type("video/x-flv", task));
        tv.refuses = 714;
        fails(Reason.WRONG_FORMAT, () -> television.open("http://h/a", "video/x-flv", "", task));
        tv.refuses = 716;
        fails(Reason.UNSUPPORTED, () -> television.open("http://h/a", "video/x-flv", "", task));
        tv.close();
        fails(Reason.UNREACHABLE, () -> television.status(task));
    }

    @Test
    public void mediaServersAreNoTelevisions() {
        server.handler =
                request ->
                        FileServer.Answer.text(
                                200,
                                "<root><device><service><serviceType>urn:schemas-upnp-org:service:AVTransport:1"
                                        + "</serviceType><controlURL>http://example.com/x</controlURL></service></device></root>");
        fails(Reason.WRONG_FORMAT, () -> Television.connect(web, server.root + "/x.xml", task));
    }

    @Test
    public void onlyTheDeviceItselfIsServed() throws Exception {
        Relay relay = new Relay(InetAddress.getByName("127.0.0.1"), InetAddress.getByName("127.0.0.9"));
        String address = relay.publish(new WebContent(web, server.root + "/film", Map.of()), "a.mkv");
        assertThrows(IOException.class, () -> new URL(address).openStream());
        assertEquals(0, server.requests.size());
        relay.close();
    }

    @Test
    public void typesComeFromTheServerOrTheName() {
        assertEquals("video/mp4", VideoTypes.of("video/mp4; charset=x", "a"));
        assertEquals("video/x-matroska", VideoTypes.of("application/octet-stream", "a.MKV"));
        assertEquals("video/mp2t", VideoTypes.of("", "live.ts"));
        for (String list : List.of("application/x-mpegURL", "application/dash+xml", "text/html", "audio/mpeg"))
            assertEquals(list, "", VideoTypes.of(list, "a.mp4"));
        assertEquals("", VideoTypes.of("", "a.m3u8"));
    }
}
