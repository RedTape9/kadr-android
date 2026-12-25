package dev.kadr;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.DeflaterOutputStream;

public class TextTracksTest {
    private static byte[] resource(String name) throws IOException {
        try (InputStream in = TextTracksTest.class.getResourceAsStream(name)) {
            return in.readAllBytes();
        }
    }

    private static long read;

    private static TextTracks open(byte[] file) throws IOException {
        read = 0;
        return TextTracks.open(
                new TextTracks.Source() {
                    public long size() {
                        return file.length;
                    }

                    public int read(long position, byte[] to) {
                        int count = (int) Math.min(to.length, file.length - position);
                        if (count <= 0) return -1;
                        System.arraycopy(file, (int) position, to, 0, count);
                        read += count;
                        return count;
                    }
                });
    }

    private static List<String> texts(TextTracks tracks, int index, long near) throws IOException {
        Captions[] last = new Captions[1];
        tracks.read(
                index,
                near,
                () -> true,
                captions -> {
                    last[0] = captions;
                    return true;
                });
        return last[0].cues().stream()
                .map(cue -> cue.start() + "-" + cue.end() + " " + cue.text())
                .collect(Collectors.toList());
    }

    private static final List<String> GERMAN =
            List.of("1000-2500 Hallo Größe", "5000-6000 Zweite Zeile\nund mehr", "14000-15250 Spät");

    @Test
    public void readsMatroska() throws IOException {
        TextTracks tracks = open(resource("/text.mkv"));
        assertEquals(
                List.of(
                        new TextTracks.Info(0, "de", "", false, true, false),
                        new TextTracks.Info(1, "en", "Signs", true, true, true)),
                tracks.infos());
        assertTrue(tracks.indexed(0));
        assertEquals(GERMAN, texts(tracks, 0, 0));
        assertEquals(GERMAN, texts(tracks, 0, 14_500));
        assertEquals(
                List.of("1000-2500 Hello Größe", "5000-6000 Zweite Zeile\nund mehr", "14000-15250 Late, really"),
                texts(tracks, 1, 0));
    }

    @Test
    public void readsMatroskaWithoutAnIndex() throws IOException {
        byte[] file = resource("/text.mkv");
        for (int i = 0; i < file.length - 4; i++)
            if (file[i] == 0x1C && file[i + 1] == 0x53 && (file[i + 2] & 0xff) == 0xBB && file[i + 3] == 0x6B)
                file[i + 3] = 0x6C;
        assertFalse(open(file).indexed(0));
        assertEquals(GERMAN, texts(open(file), 0, 0));
        assertEquals(GERMAN, texts(open(file), 0, 9000));
    }

    @Test
    public void readsMp4() throws IOException {
        TextTracks tracks = open(resource("/text.mp4"));
        assertEquals(
                List.of("de", "fr"),
                tracks.infos().stream().map(TextTracks.Info::language).collect(Collectors.toList()));
        assertTrue(tracks.infos().get(0).text());
        assertEquals(GERMAN, texts(tracks, 0, 0));
    }

    private static byte[] join(Object... parts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Object part : parts)
            if (part instanceof byte[] bytes) out.write(bytes);
            else if (part instanceof Integer number) out.write(number);
            else out.write(part.toString().getBytes("UTF-8"));
        return out.toByteArray();
    }

    private static byte[] element(int id, Object... parts) throws IOException {
        byte[] content = join(parts);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int shift = 24; shift >= 0; shift -= 8) if (id >>> shift != 0) out.write(id >>> shift);
        out.write(0x08);
        for (int shift = 24; shift >= 0; shift -= 8) out.write(content.length >>> shift);
        out.write(content);
        return out.toByteArray();
    }

    private static byte[] endless(int id, Object... parts) throws IOException {
        byte[] name = {(byte) (id >>> 24), (byte) (id >>> 16), (byte) (id >>> 8), (byte) id};
        return join(name, 0xff, join(parts));
    }

    private static byte[] track(int number, byte[]... more) throws IOException {
        return element(
                0xAE,
                element(0xD7, number),
                element(0x83, 0x11),
                element(0x86, "S_TEXT/UTF8"),
                join((Object[]) more));
    }

    private static byte[] packed(int method, String prefix) throws IOException {
        return element(
                0x6D80,
                element(
                        0x6240,
                        element(0x5034, element(0x4254, method), element(0x4255, prefix))));
    }

    @Test
    public void unpacksAndCopesWithLiveRecordings() throws IOException {
        ByteArrayOutputStream deflated = new ByteArrayOutputStream();
        try (OutputStream out = new DeflaterOutputStream(deflated)) {
            out.write("Gepackt".getBytes());
        }
        byte[] file =
                join(
                        element(0x1A45DFA3, element(0x4282, "matroska")),
                        endless(
                                0x18538067,
                                element(
                                        0x1654AE6B,
                                        track(1, packed(0, "")),
                                        track(2, packed(3, "Vorn ")),
                                        track(3, element(0x22B59C, "und"), element(0x55AA, 1))),
                                endless(
                                        0x1F43B675,
                                        element(0xE7, 0x03, 0xE8),
                                        element(0xA3, 0x81, 0, 10, 0x80, deflated.toByteArray()),
                                        element(0xA0, element(0xA1, 0x82, 0, 0, 0, "hinten"), element(0x9B, 50)),
                                        element(0xA3, 0x83, 0, 0, 0x80, "eins")),
                                endless(
                                        0x1F43B675,
                                        element(0xE7, 0x07, 0xD0),
                                        element(0xA3, 0x83, 0, 0, 0x80, "zwei"),
                                        0xA3)));
        TextTracks tracks = open(file);
        assertEquals("en", tracks.infos().get(0).language());
        assertEquals("", tracks.infos().get(2).language());
        assertEquals(List.of("1010-6010 Gepackt"), texts(tracks, 0, 0));
        assertEquals(List.of("1000-1050 Vorn hinten"), texts(tracks, 1, 0));
        assertEquals(List.of("1000-2000 eins", "2000-7000 zwei"), texts(tracks, 2, 0));
    }

    @Test
    public void onlyNeedsASmallPartOfALargeFile() throws IOException {
        List<Object> clusters = new ArrayList<>();
        for (int i = 0; i < 20; i++)
            clusters.add(
                    element(
                            0x1F43B675,
                            element(0xE7, i * 4, 0),
                            element(0xA3, 0x84, 0, 0, 0x80, new byte[500_000]),
                            element(0xA0, element(0xA1, 0x81, 0, 0, 0, "Text " + i), element(0x9B, 100))));
        byte[] file =
                join(
                        element(0x1A45DFA3),
                        element(0x18538067, element(0x1654AE6B, track(1)), join(clusters.toArray())));
        assertEquals(20, texts(open(file), 0, 0).size());
        assertTrue(read + " bytes", read < file.length / 10);
    }

    @Test
    public void hugeTextsDoNotFillTheMemory() {
        CueBuilder builder = new CueBuilder(TextTracks.Format.PLAIN, new byte[0], "");
        byte[] text = new byte[60_000], tooLong = new byte[70_000];
        Arrays.fill(text, (byte) 'a');
        Arrays.fill(tooLong, (byte) 'a');
        builder.add(0, 1, tooLong);
        for (int i = 1; i < 2000; i++) builder.add(i, i + 1, text);
        int kept = builder.build().cues().size();
        assertTrue("" + kept, kept > 100 && kept < 300);
    }

    @Test
    public void stopsWhenNobodyListens() throws IOException {
        TextTracks tracks = open(resource("/text.mkv"));
        int[] calls = {0};
        tracks.read(0, 0, () -> false, captions -> ++calls[0] < 0);
        assertTrue(calls[0] <= 1);
    }

    @Test
    public void damagedFilesEndWithAnErrorAtMost() throws IOException {
        assertNull(open(new byte[100]));
        assertNull(open("RIFF".getBytes()));
        Random random = new Random(1);
        long start = System.nanoTime();
        for (String name : List.of("/text.mkv", "/text.mp4")) {
            byte[] good = resource(name);
            for (int round = 0; round < 1500; round++) {
                byte[] bad = Arrays.copyOf(good, round % 3 == 0 ? random.nextInt(good.length) + 1 : good.length);
                for (int i = 0; i < 20; i++) {
                    int area = round % 2 == 0 ? Math.min(3000, bad.length) : bad.length;
                    bad[random.nextInt(area)] = (byte) random.nextInt();
                }
                try {
                    TextTracks tracks = open(bad);
                    if (tracks == null) continue;
                    for (TextTracks.Info info : tracks.infos())
                        tracks.read(info.index(), 0, () -> true, captions -> true);
                } catch (IOException expected) {
                    // Nothing else may be thrown.
                }
            }
        }
        assertTrue(System.nanoTime() - start < 60_000_000_000L);
    }
}
