package dev.kadr.iptv;

import dev.kadr.iptv.IptvException.Reason;
import dev.kadr.iptv.XmlReader.Event;

import java.io.IOException;
import java.io.InputStream;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.*;

/** A programme guide in XMLTV format, possibly packed with gzip, xz or zip. */
public final class XmltvGuide implements Guide {
    /** For the download. */
    public static final long LIMIT = 1L << 30;

    private static final long UNPACKED_LIMIT = 4L << 30;
    private static final int LONGEST_TITLE = 300;
    private static final int LONGEST_TEXT = 2000;
    private static final int LONGEST_RATING = 20;
    private static final int MOST_NAMES = 20;
    private final Content content;
    private final XmltvTime time;
    private final String language;

    /**
     * @param language preferred one if texts are given in several, such as "de"
     */
    public XmltvGuide(Content content, String language) {
        this(content, language, ZoneOffset.UTC);
    }

    /**
     * @param zone for times without zone; the format says UTC, but some guides mean local time
     */
    public XmltvGuide(Content content, String language, ZoneId zone) {
        this.content = content;
        this.language = language;
        time = new XmltvTime(zone);
    }

    public int load(GuideSink sink, Task task) throws IOException {
        try (InputStream in = Unpacked.open(content, UNPACKED_LIMIT, task)) {
            return read(new XmlReader(in), sink);
        }
    }

    private int read(XmlReader xml, GuideSink sink) throws IOException {
        int skipped = 0;
        boolean guide = false;
        for (Event event = xml.next(); event != Event.EOF; event = xml.next()) {
            if (event == Event.END && xml.name().equals("tv")) return skipped;
            if (event != Event.START) continue;
            if (!guide && !xml.name().equals("tv")) throw new IptvException(Reason.WRONG_FORMAT);
            guide = true;
            if (xml.name().equals("channel")) {
                if (!channel(xml, sink)) skipped++;
            } else if (xml.name().equals("programme") && !programme(xml, sink)) skipped++;
        }
        throw new IptvException(guide ? Reason.DAMAGED : Reason.WRONG_FORMAT);
    }

    private boolean channel(XmlReader xml, GuideSink sink) throws IOException {
        String id = xml.attribute("id").trim();
        List<String> names = new ArrayList<>();
        children(
                xml,
                "channel",
                (name, language, text) -> {
                    if (name.equals("display-name") && !text.isEmpty() && names.size() < MOST_NAMES)
                        names.add(Names.limit(text, LONGEST_TITLE));
                });
        if (id.isEmpty() || id.length() > LONGEST_TITLE) return false;
        sink.channel(id, names);
        return true;
    }

    private boolean programme(XmlReader xml, GuideSink sink) throws IOException {
        String channel = xml.attribute("channel").trim();
        long start = time.parse(xml.attribute("start").trim());
        long stop = time.parse(xml.attribute("stop").trim());
        Map<String, String> texts = new HashMap<>();
        Set<String> preferred = new HashSet<>();
        children(
                xml,
                "programme",
                (name, language, text) -> {
                    if (text.isEmpty()) return;
                    boolean better =
                            !this.language.isEmpty()
                                    && language.toLowerCase(Locale.ROOT).startsWith(this.language)
                                    && preferred.add(name);
                    if (better || !texts.containsKey(name)) texts.put(name, text);
                });
        if (channel.isEmpty() || channel.length() > LONGEST_TITLE || start == XmltvTime.INVALID)
            return false;
        sink.programme(
                new Programme(
                        channel,
                        start,
                        stop == XmltvTime.INVALID || stop <= start ? 0 : stop,
                        text(texts, "title", LONGEST_TITLE),
                        text(texts, "sub-title", LONGEST_TITLE),
                        text(texts, "desc", LONGEST_TEXT),
                        text(texts, "category", LONGEST_TITLE),
                        text(texts, "icon", LONGEST_TEXT),
                        episode(text(texts, "episode-num", LONGEST_TITLE)),
                        text(texts, "rating", LONGEST_RATING)));
        return true;
    }

    private static String text(Map<String, String> texts, String name, int length) {
        return Names.limit(texts.getOrDefault(name, ""), length);
    }

    /** The notation "0.4.0/1" counts from zero. */
    private static String episode(String text) {
        String[] parts = text.replace(" ", "").split("\\.", -1);
        if (parts.length < 2) return text;
        String season = count(parts[0]);
        String number = count(parts[1]);
        if (season.isEmpty() && number.isEmpty()) return "";
        return (season.isEmpty() ? "" : "S" + season) + (number.isEmpty() ? "" : "E" + number);
    }

    private static String count(String text) {
        String number = text.split("/", 2)[0];
        return number.matches("\\d{1,6}") ? "" + (Integer.parseInt(number) + 1) : "";
    }

    private interface Child {
        void accept(String name, String language, String text);
    }

    /** Hands over the direct children up to the end of the element. */
    private static void children(XmlReader xml, String parent, Child child) throws IOException {
        StringBuilder text = new StringBuilder();
        String name = "";
        String language = "";
        String source = "";
        int depth = 0;
        boolean inner = false;
        while (true) {
            switch (xml.next()) {
                case EOF -> throw new IptvException(Reason.DAMAGED);
                case TEXT -> {
                    if ((depth == 1 || inner) && text.length() < XmlReader.LONGEST) text.append(xml.text());
                }
                case START -> {
                    if (depth++ > 0) {
                        // A rating is wrapped in another element, and may have an icon.
                        inner = depth == 2 && name.equals("rating") && xml.name().equals("value");
                        continue;
                    }
                    inner = false;
                    text.setLength(0);
                    name = xml.name();
                    language = xml.attribute("lang");
                    source = xml.attribute("src");
                }
                case END -> {
                    // Also where a child was never closed.
                    if (depth == 0 || xml.name().equals(parent)) return;
                    inner = false;
                    if (--depth > 0) continue;
                    boolean icon = name.equals("icon");
                    if (icon && !source.matches("(?i)https?://.+")) continue;
                    child.accept(name, language, icon ? source : tidy(text));
                }
            }
        }
    }

    private static String tidy(CharSequence text) {
        return text.toString().trim();
    }
}
