package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

import dev.kadr.iptv.Task;

import org.junit.Test;

import java.net.*;
import java.util.*;

public class SearchTest {
    /** Answers the first question with all of these texts. */
    private static InetSocketAddress device(List<String> questions, String... answers) throws Exception {
        DatagramSocket socket = new DatagramSocket(0, InetAddress.getLoopbackAddress());
        Thread thread =
                new Thread(
                        () -> {
                            try (socket) {
                                DatagramPacket question = new DatagramPacket(new byte[2000], 2000);
                                socket.receive(question);
                                questions.add(new String(question.getData(), 0, question.getLength(), UTF_8));
                                for (String answer : answers) {
                                    byte[] bytes = answer.getBytes(UTF_8);
                                    socket.send(
                                            new DatagramPacket(bytes, bytes.length, question.getSocketAddress()));
                                }
                            } catch (Exception failure) {
                                throw new AssertionError(failure);
                            }
                        });
        thread.setDaemon(true);
        thread.start();
        return new InetSocketAddress(InetAddress.getLoopbackAddress(), socket.getLocalPort());
    }

    @Test
    public void believesOnlyDevicesThatSpeakForThemselves() throws Exception {
        List<String> questions = new ArrayList<>(), found = new ArrayList<>();
        InetSocketAddress device =
                device(
                        questions,
                        "HTTP/1.1 200 OK\r\nST: x\r\nLocation: http://127.0.0.1:80/desc.xml\r\n\r\n",
                        "HTTP/1.1 200 OK\r\nLOCATION: http://example.com/desc.xml\r\n\r\n",
                        "nonsense");
        Ssdp.search(device, "uuid:1", 500, found::add, new Task());
        assertEquals(List.of("http://127.0.0.1:80/desc.xml"), found);
        assertTrue(questions.get(0), questions.get(0).contains("\r\nST: uuid:1\r\n"));
    }

    @Test
    public void findsMediaServers() throws Exception {
        List<String> questions = new ArrayList<>(), found = new ArrayList<>();
        InetSocketAddress device =
                device(
                        questions,
                        "{\"Address\":\"http://192.168.1.5:8096\",\"Id\":\"1\",\"Name\":\"Wohnzimmer\"}",
                        "{\"Address\":\"file:///x\",\"Name\":\"Evil\"}",
                        "{");
        Announcements.search(device, "Jellyfin", 500, (name, address) -> found.add(name + " " + address), new Task());
        assertEquals(List.of("Wohnzimmer http://192.168.1.5:8096"), found);
        assertEquals("who is JellyfinServer?", questions.get(0));
    }
}
