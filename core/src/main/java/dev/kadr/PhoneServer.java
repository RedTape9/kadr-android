package dev.kadr;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Shows a form on a phone in the home network and takes its answer once. The address contains a
 * random code; whoever does not know it learns nothing. What is sent is not encrypted.
 */
public final class PhoneServer implements Closeable {
    public enum Kind {
        LINE,
        LINES,
        HIDDEN
    }

    public record Field(String label, Kind kind) {}

    /**
     * @param language tag of the texts
     * @param done shown on the phone afterwards
     */
    public record Page(
            String language, String title, String hint, String send, String done, List<Field> fields) {
        public Page {
            fields = List.copyOf(fields);
        }
    }

    static final int MOST_BYTES = 256 * 1024;
    private static final int LONGEST_LINE = 4096, MOST_LINES = 100, MOST_MISTAKES = 50;
    private static final int PATIENCE = 5000;
    private static final long LONGEST = 15_000;
    private static final int CODE = 16;
    private static final String LETTERS = "abcdefghijkmnpqrstuvwxyz23456789";
    private final ServerSocket socket;
    private final String host, code;
    private final Page page;
    private final Consumer<List<String>> received;
    private final AtomicBoolean answered = new AtomicBoolean();
    private volatile Socket current;

    /**
     * Starts to listen.
     *
     * @param address of this device in the home network
     * @param received gets one text per field, on a thread of its own
     */
    public PhoneServer(InetAddress address, Page page, Consumer<List<String>> received)
            throws IOException {
        if (address.isAnyLocalAddress() || !near(address))
            throw new IOException("Not an address of a home network");
        this.page = page;
        this.received = received;
        socket = new ServerSocket(0, 4, address);
        host = address.getHostAddress() + ":" + socket.getLocalPort();
        StringBuilder random = new StringBuilder();
        SecureRandom source = new SecureRandom();
        for (int i = 0; i < CODE; i++)
            random.append(LETTERS.charAt(source.nextInt(LETTERS.length())));
        code = random.toString();
        Thread thread = new Thread(this::serve, "Phone input");
        thread.setDaemon(true);
        thread.start();
    }

    private static boolean near(InetAddress address) {
        return address instanceof Inet4Address
                && (address.isSiteLocalAddress()
                        || address.isLinkLocalAddress()
                        || address.isLoopbackAddress());
    }

    /** What the phone has to open. */
    public String address() {
        return "http://" + host + "/" + code;
    }

    @Override
    public void close() {
        try {
            socket.close();
            Socket open = current;
            // An answer on its way to the phone still gets there.
            if (open != null && !answered.get()) open.close();
        } catch (IOException ignored) {
            // Nobody listens any more, which is all that matters.
        }
    }

    private void serve() {
        int mistakes = 0;
        while (!socket.isClosed() && mistakes < MOST_MISTAKES) {
            try (Socket phone = socket.accept()) {
                current = phone;
                // The system may hand over one more connection although nobody listens any more.
                if (socket.isClosed()) break;
                if (near(phone.getInetAddress()) && !answer(phone)) mistakes++;
            } catch (IOException broken) {
                // The next one may work.
            } finally {
                current = null;
            }
            if (answered.get()) break;
        }
        close();
    }

    /** Returns whether the code was right. */
    private boolean answer(Socket phone) throws IOException {
        phone.setSoTimeout(PATIENCE);
        Limited in = new Limited(new BufferedInputStream(phone.getInputStream()));
        OutputStream out = phone.getOutputStream();
        String[] request = in.line().split(" ");
        Map<String, String> headers = new HashMap<>();
        for (String line; !(line = in.line()).isEmpty(); ) {
            int colon = line.indexOf(':');
            if (colon > 0)
                headers.put(
                        line.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                        line.substring(colon + 1).trim());
            if (headers.size() > MOST_LINES) throw new IOException("Too many headers");
        }
        // A foreign name for this address would be the attempt of a website to get in here.
        boolean known =
                request.length == 3
                        && host.equals(headers.get("host"))
                        && same(request[1], "/" + code);
        if (!known) {
            send(out, "404 Not Found", "");
            return false;
        }
        if (request[0].equals("GET")) send(out, "200 OK", form());
        else if (request[0].equals("POST")) take(in, headers.get("content-length"), out);
        else send(out, "405 Method Not Allowed", "");
        return true;
    }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private void take(Limited in, String length, OutputStream out) throws IOException {
        int bytes = length != null && length.matches("\\d{1,7}") ? Integer.parseInt(length) : -1;
        if (bytes < 0 || bytes > MOST_BYTES) {
            send(out, "413 Content Too Large", "");
            return;
        }
        List<String> values;
        try {
            values = values(in.text(bytes));
        } catch (IllegalArgumentException damaged) {
            send(out, "400 Bad Request", "");
            return;
        }
        answered.set(true);
        socket.close();
        received.accept(values);
        send(out, "200 OK", document("<p>" + escape(page.done()) + "</p>"));
    }

    private List<String> values(String form) throws UnsupportedEncodingException {
        String[] result = new String[page.fields().size()];
        Arrays.fill(result, "");
        for (String pair : form.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length < 2 || !parts[0].matches("f\\d{1,2}")) continue;
            int field = Integer.parseInt(parts[0].substring(1));
            if (field >= result.length) continue;
            String text = URLDecoder.decode(parts[1], "UTF-8").trim();
            boolean lines = page.fields().get(field).kind() == Kind.LINES;
            result[field] = lines ? text.replace("\r\n", "\n") : text.replaceAll("\\s+", " ");
        }
        return Arrays.asList(result);
    }

    private String form() {
        StringBuilder fields = new StringBuilder("<p>" + escape(page.hint()) + "</p>");
        fields.append("<form method=\"post\" autocomplete=\"off\">");
        for (int i = 0; i < page.fields().size(); i++) {
            Field field = page.fields().get(i);
            String name = " name=\"f" + i + "\" autocapitalize=\"off\" spellcheck=\"false\"";
            fields.append("<label>").append(escape(field.label()));
            fields.append(
                    switch (field.kind()) {
                        case LINE -> "<input type=\"text\"" + name + ">";
                        case HIDDEN -> "<input type=\"password\"" + name + ">";
                        case LINES -> "<textarea rows=\"8\"" + name + "></textarea>";
                    });
            fields.append("</label>");
        }
        return document(fields + "<button>" + escape(page.send()) + "</button></form>");
    }

    private String document(String body) {
        boolean leftwards = page.language().startsWith("ar");
        return "<!DOCTYPE html><html lang=\""
                + escape(page.language())
                + (leftwards ? "\" dir=\"rtl" : "")
                + "\"><head><meta charset=\"utf-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
                + "<title>Kadr</title><style>"
                + "body{background:#101314;color:#f4f6f5;font:1.1em sans-serif;margin:1.5em}"
                + "label{display:block;margin:1em 0}"
                + "input,textarea{box-sizing:border-box;width:100%;margin-top:.4em;padding:.8em;"
                + "font:inherit;color:inherit;background:#202527;border:1px solid #a0abaa;"
                + "border-radius:.6em}"
                + "button{width:100%;padding:1em;font:inherit;border:0;border-radius:.9em;"
                + "background:#acf7c5;color:#101314}"
                + "</style></head><body><h1>"
                + escape(page.title())
                + "</h1>"
                + body
                + "</body></html>";
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static void send(OutputStream out, String status, String body) throws IOException {
        byte[] content = body.getBytes(StandardCharsets.UTF_8);
        String head =
                "HTTP/1.1 "
                        + status
                        + "\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: "
                        + content.length
                        + "\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer"
                        + "\r\nX-Content-Type-Options: nosniff\r\nContent-Security-Policy:"
                        + " default-src 'none'; style-src 'unsafe-inline'; form-action 'self';"
                        + " frame-ancestors 'none'\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(content);
        out.flush();
    }

    /** Nobody can keep the server busy with endless or endlessly slow requests. */
    private static final class Limited {
        private final InputStream in;
        private final long until = System.nanoTime() + LONGEST * 1_000_000;

        Limited(InputStream in) {
            this.in = in;
        }

        private int read() throws IOException {
            int next = in.read();
            if (next < 0) throw new EOFException();
            if (System.nanoTime() - until > 0) throw new IOException("Too slow");
            return next;
        }

        String line() throws IOException {
            StringBuilder line = new StringBuilder();
            for (int next; (next = read()) != '\n'; ) {
                if (line.length() == LONGEST_LINE) throw new IOException("Line is too long");
                if (next != '\r') line.append((char) next);
            }
            return line.toString();
        }

        String text(int bytes) throws IOException {
            byte[] text = new byte[bytes];
            for (int i = 0; i < bytes; i++) text[i] = (byte) read();
            return new String(text, StandardCharsets.UTF_8);
        }
    }
}
