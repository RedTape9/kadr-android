package dev.kadr;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static org.junit.Assert.*;

import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.*;
import java.net.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SourceCheckTest {
    private ServerSocket server;
    private final List<String> request = Collections.synchronizedList(new ArrayList<>());

    @Before
    public void listen() throws IOException {
        server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
    }

    @After
    public void close() throws IOException {
        server.close();
    }

    private String answer(String status) {
        Thread thread =
                new Thread(
                        () -> {
                            try (Socket client = server.accept()) {
                                var in =
                                        new BufferedReader(
                                                new InputStreamReader(
                                                        client.getInputStream(), ISO_8859_1));
                                for (String line; !(line = in.readLine()).isEmpty(); )
                                    request.add(line);
                                String head = "HTTP/1.1 " + status + "\r\nContent-Length: 0\r\n\r\n";
                                client.getOutputStream().write(head.getBytes(ISO_8859_1));
                            } catch (IOException ignored) {
                                // The test notices the missing answer.
                            }
                        });
        thread.setDaemon(true);
        thread.start();
        return "127.0.0.1:" + server.getLocalPort() + "/live";
    }

    @Test
    public void statusExplainsTheFailure() {
        assertEquals(
                Failure.DENIED,
                SourceCheck.of("http://" + answer("403 Forbidden"), MediaOptions.DEFAULT));
        assertEquals(
                Failure.NOT_FOUND,
                SourceCheck.of("http://" + answer("404 Not Found"), MediaOptions.DEFAULT));
        assertEquals(
                Failure.FORMAT, SourceCheck.of("http://" + answer("200 OK"), MediaOptions.DEFAULT));
    }

    @Test
    public void asksLikeTheEngine() {
        SourceCheck.of(
                "http://me:secret@" + answer("200 OK"),
                MediaOptions.DEFAULT.withUserAgent("TV").withReferer("https://a.example/"));
        assertTrue(request.toString(), request.contains("User-Agent: TV"));
        assertTrue(request.toString(), request.contains("Referer: https://a.example/"));
        assertTrue(request.toString(), request.contains("Authorization: Basic bWU6c2VjcmV0"));
    }

    @Test
    public void unreachableOrUnknownServersAreNetworkFailures() throws IOException {
        int port = server.getLocalPort();
        server.close();
        assertEquals(
                Failure.NETWORK, SourceCheck.of("http://127.0.0.1:" + port, MediaOptions.DEFAULT));
        assertEquals(
                Failure.NETWORK, SourceCheck.of("rtsp://127.0.0.1/live", MediaOptions.DEFAULT));
        assertEquals(Failure.NETWORK, SourceCheck.of("http://", MediaOptions.DEFAULT));
    }
}
