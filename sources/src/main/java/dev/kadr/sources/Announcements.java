package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Json;
import dev.kadr.iptv.Task;

import java.io.ByteArrayInputStream;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Map;
import java.util.function.BiConsumer;

/** Jellyfin and Emby answer a call to everybody in the network. */
public final class Announcements {
    private static final int PORT = 7359;

    private Announcements() {}

    /**
     * @param product Jellyfin or Emby
     * @param found gets name and address, possibly several times
     */
    public static void search(
            String product, int millis, BiConsumer<String, String> found, Task task)
            throws SourceException {
        search(new InetSocketAddress("255.255.255.255", PORT), product, millis, found, task);
    }

    @SuppressWarnings("unchecked")
    static void search(
            SocketAddress to, String product, int millis, BiConsumer<String, String> found, Task task)
            throws SourceException {
        Ssdp.ask(
                to,
                "who is " + product + "Server?",
                millis,
                (sender, answer) -> {
                    Object json = Json.read(new ByteArrayInputStream(answer.getBytes(UTF_8)));
                    if (!(json instanceof Map<?, ?> map)) return;
                    Map<String, Object> server = (Map<String, Object>) map;
                    String address = Json.text(server, "Address");
                    found.accept(Json.text(server, "Name"), Web.url(address).toString());
                },
                task);
    }
}
