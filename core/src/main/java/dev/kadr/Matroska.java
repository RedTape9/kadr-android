package dev.kadr;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** Text tracks of Matroska and WebM files. */
final class Matroska extends TextTracks {
    static final long HEADER = 0x1A45DFA3L;
    private static final long SEGMENT = 0x18538067L,
            SEEK_HEAD = 0x114D9B74L,
            SEEK = 0x4DBB,
            INFO = 0x1549A966L,
            TRACKS = 0x1654AE6BL,
            CLUSTER = 0x1F43B675L,
            CUES = 0x1C53BB6BL;
    private static final int SUBTITLES = 0x11, UNPACKED = 1 << 20, ENTRIES = 1_000_000;

    /** Offsets of the content of an element and of what follows it. */
    private record Element(long id, long start, long end) {}

    /**
     * @param packing 0 for none, 1 for deflate, 2 for a common beginning in {@link #prefix}, 3
     *     for anything that cannot be read
     */
    private record Entry(long number, Info info, Format format, byte[] header, int packing, byte[] prefix) {}

    /** Where a piece of a track lies; the place inside the cluster is -1 if unknown. */
    private record Point(long time, long track, long cluster, long inside) {}

    private final FileBytes file;
    private final List<Entry> entries = new ArrayList<>();
    private final long base, end;
    private long scale = 1_000_000, first = -1, cues = -1, tracks = -1;

    Matroska(FileBytes file) throws IOException {
        this.file = file;
        Element segment = element(element(0, file.size).end(), file.size);
        if (segment.id() != SEGMENT) throw new IOException("No segment");
        base = segment.start();
        end = segment.end();
        for (long at = base; at < end; ) {
            Element part = element(at, end);
            if (part.id() == SEEK_HEAD) seekHead(part);
            else if (part.id() == INFO) info(part);
            else if (part.id() == TRACKS) tracks(part);
            else if (part.id() == CUES) cues = at;
            else if (part.id() == CLUSTER) {
                first = at;
                break;
            }
            at = part.end();
        }
        if (entries.isEmpty() && tracks >= 0) {
            Element part = element(tracks, end);
            if (part.id() == TRACKS) tracks(part);
        }
    }

    /** Elements of unknown length reach to the end of what surrounds them. */
    private Element element(long at, long limit) throws IOException {
        int lead = file.u8(at);
        int idLength = Integer.numberOfLeadingZeros(lead) - 23;
        if (idLength > 4) throw new IOException("Damaged");
        long id = file.number(at, idLength);
        long sizeAt = at + idLength;
        int mark = file.u8(sizeAt);
        int length = Integer.numberOfLeadingZeros(mark) - 23;
        if (length > 8) throw new IOException("Damaged");
        long size = file.number(sizeAt, length) & (1L << 7 * length) - 1;
        long start = sizeAt + length;
        boolean unknown = size == (1L << 7 * length) - 1;
        if (!unknown && size < 0) throw new IOException("Damaged");
        return new Element(id, start, unknown || size > limit - start ? limit : start + size);
    }

    private interface Visitor {
        void visit(Element child) throws IOException;
    }

    private void children(Element parent, Visitor visitor) throws IOException {
        int count = 0;
        for (long at = parent.start(); at < parent.end() && count++ < ENTRIES; ) {
            Element child = element(at, parent.end());
            visitor.visit(child);
            at = child.end();
        }
    }

    private long number(Element element) throws IOException {
        long length = element.end() - element.start();
        if (length > 8) throw new IOException("Damaged");
        return file.number(element.start(), (int) length);
    }

    private byte[] bytes(Element element) throws IOException {
        return file.bytes(element.start(), element.end() - element.start());
    }

    private String text(Element element) throws IOException {
        return new String(bytes(element), StandardCharsets.UTF_8).replace("\0", "").trim();
    }

    private void seekHead(Element head) throws IOException {
        children(
                head,
                seek -> {
                    if (seek.id() != SEEK) return;
                    long[] found = new long[2];
                    children(
                            seek,
                            part -> {
                                if (part.id() == 0x53AB) found[0] = number(part);
                                if (part.id() == 0x53AC) found[1] = number(part);
                            });
                    if (found[0] == CUES) cues = base + found[1];
                    if (found[0] == TRACKS) tracks = base + found[1];
                });
    }

    private void info(Element info) throws IOException {
        children(
                info,
                part -> {
                    if (part.id() == 0x2AD7B1) scale = Math.max(1, number(part));
                });
    }

    private void tracks(Element list) throws IOException {
        children(
                list,
                part -> {
                    if (part.id() == 0xAE) track(part);
                });
    }

    private void track(Element track) throws IOException {
        long[] numbers = {0, 0, 0, 0};
        String[] texts = {"", "", "", ""};
        byte[][] data = {new byte[0], new byte[0]};
        children(
                track,
                part -> {
                    switch ((int) part.id()) {
                        case 0xD7 -> numbers[0] = number(part);
                        case 0x83 -> numbers[1] = number(part);
                        case 0x55AA -> numbers[2] = number(part);
                        case 0x86 -> texts[0] = text(part);
                        case 0x536E -> texts[1] = text(part);
                        case 0x22B59C -> texts[2] = text(part);
                        case 0x22B59D -> texts[3] = text(part);
                        case 0x63A2 -> {
                            // Video tracks can carry much more.
                            if (part.end() - part.start() < UNPACKED) data[0] = bytes(part);
                        }
                        case 0x6D80 -> numbers[3] = encodings(part, data);
                        default -> {}
                    }
                });
        if (numbers[1] != SUBTITLES) return;
        Format format = numbers[3] == 3 ? Format.OTHER : format(texts[0]);
        // The specification says that a missing language means English.
        String language = !texts[3].isEmpty() ? texts[3] : texts[2].isEmpty() ? "eng" : texts[2];
        Info info =
                new Info(
                        entries.size(),
                        Languages.tag(language),
                        texts[1],
                        numbers[2] == 1,
                        format != Format.OTHER,
                        format == Format.ASS);
        entries.add(new Entry(numbers[0], info, format, data[0], (int) numbers[3], data[1]));
    }

    private static Format format(String codec) {
        return switch (codec) {
            case "S_TEXT/UTF8", "S_TEXT/ASCII", "S_TEXT/WEBVTT" -> Format.PLAIN;
            case "S_TEXT/ASS", "S_TEXT/SSA", "S_ASS", "S_SSA" -> Format.ASS;
            default -> Format.OTHER;
        };
    }

    private long encodings(Element encodings, byte[][] data) throws IOException {
        long[] result = {0, 0};
        children(
                encodings,
                encoding -> {
                    result[1]++;
                    long[] kind = {0, 0};
                    children(
                            encoding,
                            part -> {
                                if (part.id() == 0x5033) kind[0] = number(part);
                                if (part.id() != 0x5034) return;
                                children(
                                        part,
                                        setting -> {
                                            if (setting.id() == 0x4254) kind[1] = number(setting);
                                            if (setting.id() == 0x4255) data[1] = bytes(setting);
                                        });
                            });
                    boolean compressed = kind[0] == 0;
                    result[0] = compressed && kind[1] == 0 ? 1 : compressed && kind[1] == 3 ? 2 : 3;
                });
        return result[1] > 1 ? 3 : result[0];
    }

    @Override
    public List<Info> infos() {
        List<Info> result = new ArrayList<>();
        for (Entry entry : entries) result.add(entry.info());
        return result;
    }

    @Override
    public boolean indexed(int index) throws IOException {
        for (Point point : points())
            if (point.track() == entries.get(index).number()) return true;
        return false;
    }

    @Override
    public void read(int index, long near, BooleanSupplier going, Listener listener)
            throws IOException {
        Entry entry = entries.get(index);
        if (entry.format() == Format.OTHER) return;
        Collector collector =
                new Collector(
                        new CueBuilder(entry.format(), entry.header(), entry.info().language()),
                        listener);
        List<Point> points = points();
        List<Point> own = new ArrayList<>();
        for (Point point : points) if (point.track() == entry.number()) own.add(point);
        if (!own.isEmpty()) indexed(entry, own, near, going, collector);
        else if (first >= 0) {
            long start = first;
            for (Point point : points)
                if (point.time() <= near) start = Math.max(start, point.cluster());
            boolean more = true;
            try {
                more = scan(entry, start, end, going, collector);
            } catch (EOFException cut) {
                // A file that is still being copied. What is there can be used.
            }
            if (more && start > first) scan(entry, first, start, going, collector);
        }
        collector.flush();
    }

    private List<Point> points() throws IOException {
        List<Point> result = new ArrayList<>();
        if (cues < base || cues >= end) return result;
        Element index = element(cues, end);
        if (index.id() != CUES) return result;
        children(
                index,
                point -> {
                    long[] time = {0};
                    children(
                            point,
                            part -> {
                                if (part.id() == 0xB3) time[0] = number(part) * scale / 1_000_000;
                                if (part.id() != 0xB7) return;
                                long[] place = {0, -1, -1};
                                children(
                                        part,
                                        value -> {
                                            if (value.id() == 0xF7) place[0] = number(value);
                                            if (value.id() == 0xF1) place[1] = number(value);
                                            if (value.id() == 0xF0) place[2] = number(value);
                                        });
                                if (place[1] >= 0 && result.size() < ENTRIES)
                                    result.add(
                                            new Point(
                                                    time[0], place[0], base + place[1], place[2]));
                            });
                });
        return result;
    }

    /** The index names every single piece of this track. */
    private void indexed(
            Entry entry, List<Point> points, long near, BooleanSupplier going, Collector collector)
            throws IOException {
        // What comes next is needed first, what has passed last.
        points.sort(
                Comparator.comparing((Point point) -> point.time() < near - 60_000)
                        .thenComparingLong(Point::time));
        Set<Long> done = new HashSet<>();
        for (Point point : points) {
            if (!going.getAsBoolean()) return;
            if (point.cluster() < base || point.cluster() >= end) continue;
            if (point.inside() < 0) {
                if (done.add(point.cluster())
                        && !scan(entry, point.cluster(), point.cluster() + 1, going, collector))
                    return;
                continue;
            }
            Element cluster = element(point.cluster(), end);
            if (cluster.id() != CLUSTER) continue;
            long time = clusterTime(cluster);
            Element piece = element(cluster.start() + point.inside(), cluster.end());
            if (!piece(entry, piece, time, collector)) return;
        }
    }

    private long clusterTime(Element cluster) throws IOException {
        int count = 0;
        for (long at = cluster.start(); at < cluster.end() && count++ < 8; ) {
            Element part = element(at, cluster.end());
            if (part.id() == 0xE7) return number(part);
            at = part.end();
        }
        return 0;
    }

    /** Goes through clusters that begin before the limit, from one piece to the next. */
    private boolean scan(
            Entry entry, long from, long limit, BooleanSupplier going, Collector collector)
            throws IOException {
        for (long at = from; at < limit; ) {
            if (!going.getAsBoolean()) return false;
            Element cluster = element(at, end);
            if (cluster.id() != CLUSTER) {
                at = cluster.end();
                continue;
            }
            long time = 0, next = cluster.start();
            while (next < cluster.end()) {
                Element part = element(next, cluster.end());
                // The length of live recordings is unknown, so the next one shows the end.
                if (part.id() == CLUSTER || part.id() == CUES) break;
                if (part.id() == 0xE7) time = number(part);
                else if (!piece(entry, part, time, collector)) return false;
                next = part.end();
            }
            at = Math.max(next, at + 1);
        }
        return true;
    }

    private boolean piece(Entry entry, Element part, long time, Collector collector)
            throws IOException {
        if (part.id() == 0xA3) return block(entry, part, time, -1, collector);
        if (part.id() != 0xA0) return true;
        // Looks at the first part only, unless it is of the right track.
        Element first = element(part.start(), part.end());
        if (first.id() == 0xA1 && owner(first) != entry.number()) return true;
        Element[] block = new Element[1];
        long[] duration = {-1};
        children(
                part,
                child -> {
                    if (child.id() == 0xA1) block[0] = child;
                    if (child.id() == 0x9B) duration[0] = number(child);
                });
        return block[0] == null || block(entry, block[0], time, duration[0], collector);
    }

    private long owner(Element block) throws IOException {
        int lead = file.u8(block.start());
        int length = Integer.numberOfLeadingZeros(lead) - 23;
        if (length > 4) throw new IOException("Damaged");
        return file.number(block.start(), length) & (1L << 7 * length) - 1;
    }

    private boolean block(
            Entry entry, Element block, long time, long duration, Collector collector)
            throws IOException {
        if (owner(block) != entry.number()) return true;
        long at = block.start() + Integer.numberOfLeadingZeros(file.u8(block.start())) - 23;
        short offset = (short) file.number(at, 2);
        // Text is never laced.
        if ((file.u8(at + 2) & 6) != 0) return true;
        byte[] data = unpack(entry, file.bytes(at + 3, block.end() - at - 3));
        long start = (time + offset) * scale / 1_000_000;
        long stop = duration < 0 ? -1 : (time + offset + duration) * scale / 1_000_000;
        return data == null || collector.add(start, stop, data);
    }

    private static byte[] unpack(Entry entry, byte[] data) {
        if (entry.packing() == 0) return data;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (entry.packing() == 2) {
            out.write(entry.prefix(), 0, entry.prefix().length);
            out.write(data, 0, data.length);
            return out.toByteArray();
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            byte[] buffer = new byte[4096];
            while (!inflater.finished()) {
                int count = inflater.inflate(buffer);
                if (count == 0 || out.size() > UNPACKED) return null;
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        } catch (DataFormatException damaged) {
            return null;
        } finally {
            inflater.end();
        }
    }
}
