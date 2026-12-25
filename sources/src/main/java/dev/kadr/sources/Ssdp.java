package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Task;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.function.Consumer;

/** Asks everybody in the local network at once and collects the answers. */
public final class Ssdp {
    public static final String MEDIA_SERVER = "urn:schemas-upnp-org:device:MediaServer:1";
    private static final InetSocketAddress GROUP = new InetSocketAddress("239.255.255.250", 1900);
    private static final int MOST = 200;

    private Ssdp() {}

    /**
     * Looks for UPnP devices until the time is up or the task is cancelled.
     *
     * @param target a type of device or one uuid
     * @param found gets addresses of descriptions, possibly several times
     */
    public static void search(String target, int millis, Consumer<String> found, Task task)
            throws SourceException {
        search(GROUP, target, millis, found, task);
    }

    static void search(
            SocketAddress group, String target, int millis, Consumer<String> found, Task task)
            throws SourceException {
        String question =
                "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
                        + "MX: 2\r\nST: " + target + "\r\n\r\n";
        ask(
                group,
                question,
                millis,
                (sender, answer) -> {
                    String location = location(answer);
                    // Otherwise any device could make the app call servers elsewhere.
                    if (Web.url(location).getHost().equals(sender)) found.accept(location);
                },
                task);
    }

    private static String location(String answer) {
        for (String line : answer.split("\r?\n"))
            if (line.regionMatches(true, 0, "location:", 0, 9)) return line.substring(9).trim();
        return "";
    }

    interface Answers {
        void accept(String sender, String text) throws IOException;
    }

    /** Sends the question twice, because such packets get lost easily. */
    static void ask(SocketAddress to, String question, int millis, Answers answers, Task task)
            throws SourceException {
        try (DatagramSocket socket = new DatagramSocket()) {
            task.onCancel(socket::close);
            socket.setBroadcast(true);
            byte[] bytes = question.getBytes(UTF_8);
            socket.send(new DatagramPacket(bytes, bytes.length, to));
            socket.send(new DatagramPacket(bytes, bytes.length, to));
            long end = System.nanoTime() + millis * 1_000_000L;
            for (int i = 0; i < MOST; i++) {
                int left = (int) ((end - System.nanoTime()) / 1_000_000);
                if (left <= 0) return;
                socket.setSoTimeout(left);
                DatagramPacket answer = new DatagramPacket(new byte[8192], 8192);
                socket.receive(answer);
                String text = new String(answer.getData(), 0, answer.getLength(), UTF_8);
                try {
                    answers.accept(answer.getAddress().getHostAddress(), text);
                } catch (IOException | RuntimeException nonsense) {
                    // The next answer may be better.
                }
            }
        } catch (SocketTimeoutException over) {
            // Nobody else has anything to say.
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }
}
