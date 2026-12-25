package dev.kadr.sources;

import dev.kadr.iptv.Task;

import java.io.IOException;
import java.util.Map;
import java.util.regex.*;

/** Calls actions of UPnP devices. */
final class Soap {
    private static final Pattern ERROR = Pattern.compile("<(?:\\w+:)?errorCode[^>]*>\\s*(\\d{1,4})");

    private Soap() {}

    /**
     * @param error number of the device if it has refused, otherwise 0
     */
    record Answer(int status, String text, int error) {
        /** The unescaped content of an element, or empty. */
        String value(String name) {
            Matcher found =
                    Pattern.compile(
                                    "<(?:\\w+:)?" + name + "(?:\\s[^>]*)?>(.*?)</(?:\\w+:)?" + name + ">",
                                    Pattern.DOTALL)
                            .matcher(text);
            return found.find() ? unescape(found.group(1)) : "";
        }
    }

    /**
     * @param type of the service, as the device writes it
     * @param values in the order of the specification
     */
    static Answer call(
            Web web, String control, String type, String action, Map<String, String> values, Task task)
            throws SourceException {
        StringBuilder body =
                new StringBuilder(
                        "<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope"
                                + " xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
                                + " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>");
        body.append("<u:").append(action).append(" xmlns:u=\"").append(escape(type)).append("\">");
        values.forEach(
                (name, value) ->
                        body.append('<').append(name).append('>').append(escape(value))
                                .append("</").append(name).append('>'));
        body.append("</u:").append(action).append("></s:Body></s:Envelope>");
        Map<String, String> headers =
                Map.of(
                        "Content-Type", "text/xml; charset=\"utf-8\"",
                        "SOAPACTION", "\"" + type + "#" + action + "\"");
        try (Web.Reply reply = web.exchange("POST", control, headers, body.toString(), task)) {
            String text = Web.text(reply.body(), Web.LISTING);
            Matcher error = ERROR.matcher(text);
            boolean refused = reply.status() == 500 && error.find();
            return new Answer(reply.status(), text, refused ? Integer.parseInt(error.group(1)) : 0);
        } catch (IOException | RuntimeException failure) {
            throw SourceException.of(failure, task);
        }
    }

    /** For texts and attributes. Leaves out what no XML document may contain. */
    static String escape(String text) {
        StringBuilder result = new StringBuilder();
        text.codePoints()
                .forEach(
                        c -> {
                            switch (c) {
                                case '&' -> result.append("&amp;");
                                case '<' -> result.append("&lt;");
                                case '>' -> result.append("&gt;");
                                case '"' -> result.append("&quot;");
                                case '\'' -> result.append("&apos;");
                                default -> {
                                    boolean allowed =
                                            c == '\t' || c == '\n' || c == '\r'
                                                    || c >= 0x20 && c < 0xD800
                                                    || c >= 0xE000 && c < 0xFFFE
                                                    || c >= 0x10000;
                                    if (allowed) result.appendCodePoint(c);
                                }
                            }
                        });
        return result.toString();
    }

    /** Some answers hold a second document as text. */
    static String unescape(String text) {
        String trimmed = text.trim();
        if (trimmed.startsWith("<![CDATA[") && trimmed.endsWith("]]>"))
            return trimmed.substring(9, trimmed.length() - 3);
        return trimmed.replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replaceAll("&#(?:39|x27);", "'")
                .replaceAll("&#(?:34|x22);", "\"")
                .replace("&amp;", "&");
    }
}
