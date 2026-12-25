package dev.kadr;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Text tracks of MP4 and QuickTime files that are not split into fragments. */
final class Mp4Text extends TextTracks {
    private static final int MOST = 200_000;

    private record Box(long type, long start, long end) {}

    /** What the tables of a track say; offsets of their content. */
    private static final class Entry {
        long id, scale = 1000, shift;
        String language = "", handler = "";
        Format format = Format.OTHER;
        boolean forced;
        Box times, sizes, chunks, places;
        final Set<Long> chapters = new HashSet<>();
    }

    private final FileBytes file;
    private final List<Entry> entries = new ArrayList<>();
    private long movieScale = 1000;

    Mp4Text(FileBytes file) throws IOException {
        this.file = file;
        List<Entry> all = new ArrayList<>();
        for (Box box : boxes(0, file.size))
            if (box.type() == name("moov"))
                for (Box part : boxes(box.start(), box.end())) {
                    if (part.type() == name("mvhd"))
                        movieScale = Math.max(1, file.number(part.start() + (wide(part) ? 20 : 12), 4));
                    if (part.type() == name("trak")) all.add(track(part));
                }
        Set<Long> chapters = new HashSet<>();
        for (Entry entry : all) chapters.addAll(entry.chapters);
        for (Entry entry : all)
            if (List.of("sbtl", "subt", "text", "clcp").contains(entry.handler)
                    && !chapters.contains(entry.id)) entries.add(entry);
    }

    static long name(String text) {
        long result = 0;
        for (int i = 0; i < 4; i++) result = result << 8 | text.charAt(i);
        return result;
    }

    private static String name(long type) {
        StringBuilder result = new StringBuilder();
        for (int i = 3; i >= 0; i--) result.append((char) (type >> 8 * i & 0xff));
        return result.toString();
    }

    private List<Box> boxes(long from, long end) throws IOException {
        List<Box> result = new ArrayList<>();
        for (long at = from; at + 8 <= end && result.size() < 10_000; ) {
            long size = file.number(at, 4), type = file.number(at + 4, 4);
            int header = 8;
            if (size == 1) {
                size = file.number(at + 8, 8);
                header = 16;
            }
            if (size == 0) size = end - at;
            // The last box of a file that is still being copied is cut.
            if (size < header) throw new IOException("Damaged");
            long stop = size > end - at ? end : at + size;
            result.add(new Box(type, at + header, stop));
            at = stop;
        }
        return result;
    }

    /** Whether times take 8 bytes instead of 4. */
    private boolean wide(Box box) throws IOException {
        return file.u8(box.start()) == 1;
    }

    private Entry track(Box track) throws IOException {
        Entry entry = new Entry();
        collect(track, entry, 0);
        return entry;
    }

    private void collect(Box parent, Entry entry, int depth) throws IOException {
        for (Box box : boxes(parent.start(), parent.end()))
            switch (name(box.type())) {
                case "mdia", "minf", "stbl", "edts", "tref" -> {
                    if (depth < 5) collect(box, entry, depth + 1);
                }
                case "tkhd" -> entry.id = file.number(box.start() + (wide(box) ? 20 : 12), 4);
                case "chap" -> {
                    for (long at = box.start(); at + 4 <= box.end() && entry.chapters.size() < 100; at += 4)
                        entry.chapters.add(file.number(at, 4));
                }
                case "mdhd" -> {
                    long at = box.start() + (wide(box) ? 20 : 12);
                    entry.scale = Math.max(1, file.number(at, 4));
                    entry.language = language(file.number(at + (wide(box) ? 12 : 8), 2));
                }
                case "hdlr" -> entry.handler = name(file.number(box.start() + 8, 4));
                case "elst" -> entry.shift = shift(box, entry);
                case "stsd" -> description(box, entry);
                case "stts" -> entry.times = box;
                case "stsz" -> entry.sizes = box;
                case "stsc" -> entry.chunks = box;
                case "stco", "co64" -> entry.places = box;
                default -> {}
            }
    }

    /** Three letters of 5 bits each. */
    private static String language(long packed) {
        StringBuilder result = new StringBuilder();
        for (int i = 2; i >= 0; i--) result.append((char) (0x60 + (packed >> 5 * i & 31)));
        return result.toString().matches("[a-z]{3}") ? Languages.tag(result.toString()) : "";
    }

    /** An empty edit at the start delays the track. */
    private long shift(Box box, Entry entry) throws IOException {
        long count = file.number(box.start() + 4, 4);
        if (count == 0) return 0;
        boolean wide = wide(box);
        long length = file.number(box.start() + 8, wide ? 8 : 4);
        long media = file.number(box.start() + (wide ? 16 : 12), wide ? 8 : 4);
        boolean empty = wide ? media == -1 : media == 0xffffffffL;
        return empty ? length * 1000 / movieScale : 0;
    }

    private void description(Box box, Entry entry) throws IOException {
        if (file.number(box.start() + 4, 4) == 0) return;
        String kind = name(file.number(box.start() + 12, 4));
        if (!kind.equals("tx3g") && !kind.equals("text")) return;
        entry.format = Format.TIMED;
        entry.forced = kind.equals("tx3g") && (file.number(box.start() + 24, 4) & 0x40000000) != 0;
    }

    private static boolean readable(Entry entry) {
        return entry.format != Format.OTHER
                && entry.times != null
                && entry.sizes != null
                && entry.chunks != null
                && entry.places != null;
    }

    @Override
    public List<Info> infos() {
        List<Info> result = new ArrayList<>();
        for (Entry entry : entries)
            result.add(
                    new Info(
                            result.size(), entry.language, "", entry.forced, readable(entry), false));
        return result;
    }

    @Override
    public boolean indexed(int index) {
        return true;
    }

    @Override
    public void read(int index, long near, BooleanSupplier going, Listener listener)
            throws IOException {
        Entry entry = entries.get(index);
        if (!readable(entry)) return;
        Collector collector =
                new Collector(new CueBuilder(entry.format, new byte[0], entry.language), listener);
        long common = file.number(entry.sizes.start() + 4, 4);
        long samples = Math.min(MOST, file.number(entry.sizes.start() + 8, 4));
        boolean wide = entry.places.type() == name("co64");
        long chunks = file.number(entry.places.start() + 4, 4);
        long groups = file.number(entry.chunks.start() + 4, 4);
        long runs = file.number(entry.times.start() + 4, 4);
        long sample = 0, time = 0, group = 0, run = 0, left = 0, length = 0;
        for (long chunk = 0; chunk < chunks && sample < samples; chunk++) {
            if (!going.getAsBoolean()) return;
            while (group + 1 < groups && file.number(entry.chunks.start() + 8 + 12 * (group + 1), 4) <= chunk + 1)
                group++;
            long inside = file.number(entry.chunks.start() + 8 + 12 * group + 4, 4);
            int width = wide ? 8 : 4;
            long at = file.number(entry.places.start() + 8 + width * chunk, width);
            for (long i = 0; i < inside && sample < samples; i++, sample++) {
                if (!going.getAsBoolean()) return;
                long size = common > 0 ? common : file.number(entry.sizes.start() + 12 + 4 * sample, 4);
                while (left == 0 && run < runs) {
                    left = file.number(entry.times.start() + 8 + 8 * run, 4);
                    length = file.number(entry.times.start() + 12 + 8 * run, 4);
                    run++;
                }
                long start = entry.shift + time * 1000 / entry.scale;
                long stop = entry.shift + (time + length) * 1000 / entry.scale;
                // Pauses are pieces without text.
                if (size > 2 && !collector.add(start, stop, file.bytes(at, size))) return;
                time += length;
                left = Math.max(0, left - 1);
                at += size;
            }
        }
        collector.flush();
    }
}
