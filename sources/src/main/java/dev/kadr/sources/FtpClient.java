package dev.kadr.sources;

import static java.nio.charset.StandardCharsets.UTF_8;

import dev.kadr.iptv.Task;
import dev.kadr.sources.SourceException.Reason;

import java.io.*;
import java.net.*;

import javax.net.ssl.SSLSocket;

/** One logged-in connection. Lets the server choose ports, so it works behind routers. */
final class FtpClient implements Closeable {
    private static final int TIMEOUT = 20_000;
    private final String host;
    private final boolean secure;
    private Socket control;
    private InputStream in;
    private OutputStream out;

    /** The last line of an answer. */
    private record Answer(int code, String text) {}

    FtpClient(String host, int port, boolean secure, Login login, Task task) throws SourceException {
        this.host = host;
        this.secure = secure;
        try {
            use(open(port));
            task.onCancel(() -> RawHttp.close(control));
            expect(answer(), 2);
            if (secure) {
                expect(send("AUTH TLS"), 2);
                use(RawHttp.secure(control, host, port));
            }
            boolean anonymous = login.empty();
            Answer user = send("USER " + (anonymous ? "anonymous" : login.user()));
            if (user.code / 100 == 3)
                user = send("PASS " + (anonymous ? "kadr@example.com" : login.password()));
            if (user.code / 100 != 2)
                throw new SourceException(
                        user.code == 530 || user.code == 332 ? Reason.UNAUTHORIZED : Reason.SERVER_ERROR);
            if (secure) {
                expect(send("PBSZ 0"), 2);
                expect(send("PROT P"), 2);
            }
            // Not every server knows the command, but then it mostly sends UTF-8 anyway.
            send("OPTS UTF8 ON");
            expect(send("TYPE I"), 2);
        } catch (IOException | RuntimeException failure) {
            close();
            throw SourceException.of(failure, task);
        }
    }

    private Socket open(int port) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), TIMEOUT);
            socket.setSoTimeout(TIMEOUT);
            return socket;
        } catch (IOException failure) {
            socket.close();
            throw failure;
        }
    }

    private void use(Socket socket) throws IOException {
        control = socket;
        in = new BufferedInputStream(socket.getInputStream());
        out = socket.getOutputStream();
    }

    private Answer send(String command) throws IOException {
        // Line breaks in a name would become commands of their own.
        if (command.matches("(?s).*[\\r\\n\\x00].*")) throw new SourceException(Reason.INVALID_ADDRESS);
        out.write((command + "\r\n").getBytes(UTF_8));
        out.flush();
        return answer();
    }

    private Answer answer() throws IOException {
        String first = line();
        if (!first.matches("\\d{3}.*")) throw new SourceException(Reason.WRONG_FORMAT);
        String code = first.substring(0, 3), last = first;
        // 220-Welcome ... 220 Ready
        for (int i = 0; first.startsWith("-", 3) && !last.startsWith(code + " "); i++) {
            if (i > 1000) throw new SourceException(Reason.WRONG_FORMAT);
            last = line();
        }
        return new Answer(Integer.parseInt(code), last);
    }

    private String line() throws IOException {
        return RawHttp.line(in);
    }

    private static void expect(Answer answer, int kind) throws SourceException {
        if (answer.code / 100 == kind) return;
        throw new SourceException(
                switch (answer.code) {
                    case 530, 532 -> Reason.UNAUTHORIZED;
                    case 550, 450 -> Reason.NOT_FOUND;
                    default -> Reason.SERVER_ERROR;
                });
    }

    /** Only the port counts: many servers behind routers report an address of their own network. */
    private Socket data() throws IOException {
        Answer extended = send("EPSV");
        int port;
        var simple = java.util.regex.Pattern.compile("\\(\\|\\|\\|(\\d{1,5})\\|\\)").matcher(extended.text);
        if (extended.code == 229 && simple.find()) port = Integer.parseInt(simple.group(1));
        else {
            Answer passive = send("PASV");
            var parts =
                    java.util.regex.Pattern.compile("\\d+,\\d+,\\d+,\\d+,(\\d{1,3}),(\\d{1,3})")
                            .matcher(passive.text);
            if (passive.code != 227 || !parts.find()) throw new SourceException(Reason.SERVER_ERROR);
            port = Integer.parseInt(parts.group(1)) * 256 + Integer.parseInt(parts.group(2));
        }
        return open(port);
    }

    private InputStream transfer(String command) throws IOException {
        Socket data = data();
        try {
            expect(send(command), 1);
            if (secure) data = RawHttp.secure(data, host, data.getPort());
            return data.getInputStream();
        } catch (IOException | RuntimeException failure) {
            data.close();
            throw failure;
        }
    }

    /**
     * Lines about the content of a folder.
     *
     * @param precise whether they have the form of MLSD
     */
    record Listing(String text, boolean precise) {}

    Listing list(String path) throws IOException {
        expect(send("CWD " + path), 2);
        try (InputStream lines = transfer("MLSD")) {
            return new Listing(Web.text(lines, Web.LISTING), true);
        } catch (SourceException unknown) {
            if (unknown.reason() != Reason.SERVER_ERROR) throw unknown;
        }
        try (InputStream lines = transfer("LIST")) {
            return new Listing(Web.text(lines, Web.LISTING), false);
        }
    }

    /** -1 if the server does not tell. */
    long size(String path) throws IOException {
        Answer answer = send("SIZE " + path);
        if (answer.code == 550) throw new SourceException(Reason.NOT_FOUND);
        String size = answer.text.substring(Math.min(4, answer.text.length())).trim();
        return answer.code == 213 && size.matches("\\d{1,18}") ? Long.parseLong(size) : -1;
    }

    /** Changes with the file, or empty. */
    String version(String path) throws IOException {
        Answer answer = send("MDTM " + path);
        return answer.code == 213 ? answer.text : "";
    }

    /** Whether a transfer can start at this position. */
    boolean restart(long from) throws IOException {
        return send("REST " + from).code == 350;
    }

    InputStream read(String path) throws IOException {
        return transfer("RETR " + path);
    }

    public void close() {
        if (control != null) RawHttp.close(control);
    }
}
