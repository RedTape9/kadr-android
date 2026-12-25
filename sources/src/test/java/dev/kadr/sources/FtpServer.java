package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.*;
import java.net.*;
import java.util.*;

/** Just enough FTP to test against. */
final class FtpServer implements AutoCloseable {
    final Map<String, byte[]> files = new HashMap<>();
    final List<String> commands = Collections.synchronizedList(new ArrayList<>());
    final int port;
    String listing = "";
    String facts;
    boolean restarts = true, extended = true;
    private final ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());

    FtpServer() throws IOException {
        port = server.getLocalPort();
        Thread thread = new Thread(this::accept);
        thread.setDaemon(true);
        thread.start();
    }

    private void accept() {
        while (!server.isClosed())
            try {
                Socket client = server.accept();
                Thread thread = new Thread(() -> serve(client));
                thread.setDaemon(true);
                thread.start();
            } catch (IOException closed) {
                return;
            }
    }

    private void serve(Socket client) {
        try (client;
                ServerSocket data = new ServerSocket(0, 5, InetAddress.getLoopbackAddress())) {
            var in = new BufferedReader(new InputStreamReader(client.getInputStream(), UTF_8));
            var out = new PrintStream(client.getOutputStream(), true, UTF_8);
            out.print("220-Hello\r\n220 there\r\n");
            int from = 0;
            for (String line; (line = in.readLine()) != null; ) {
                commands.add(line);
                String[] parts = line.split(" ", 2);
                String path = parts.length > 1 ? parts[1] : "";
                int port = data.getLocalPort();
                switch (parts[0]) {
                    case "USER" -> out.print("331 Password\r\n");
                    case "PASS" -> out.print(path.equals("right") ? "230 In\r\n" : "530 No\r\n");
                    case "TYPE", "OPTS" -> out.print("200 OK\r\n");
                    case "CWD" -> out.print(path.equals("missing/") ? "550 No\r\n" : "250 OK\r\n");
                    case "SIZE" ->
                            out.print(files.containsKey(path) ? "213 " + files.get(path).length + "\r\n" : "550 No\r\n");
                    case "MDTM" -> out.print("213 20240101000000\r\n");
                    case "EPSV" -> out.print(extended ? "229 OK (|||" + port + "|)\r\n" : "500 What\r\n");
                    case "PASV" ->
                            out.print("227 OK (10,0,0,1," + port / 256 + "," + port % 256 + ")\r\n");
                    case "REST" -> {
                        if (restarts) from = Integer.parseInt(path);
                        out.print(restarts ? "350 OK\r\n" : "502 No\r\n");
                    }
                    case "MLSD", "LIST", "RETR" -> {
                        String text = parts[0].equals("MLSD") ? facts : listing;
                        byte[] body = parts[0].equals("RETR") ? files.get(path) : text == null ? null : text.getBytes(UTF_8);
                        if (body == null) {
                            out.print("500 What\r\n");
                            data.accept().close();
                            break;
                        }
                        out.print("150 Here\r\n");
                        try (Socket transfer = data.accept()) {
                            transfer.getOutputStream().write(body, from, body.length - from);
                        }
                        from = 0;
                        out.print("226 Done\r\n");
                    }
                    default -> out.print("500 What\r\n");
                }
            }
        } catch (IOException gone) {
            // Clients just leave.
        }
    }

    public void close() throws IOException {
        server.close();
    }
}
