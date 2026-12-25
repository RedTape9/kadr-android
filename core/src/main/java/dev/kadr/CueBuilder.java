package dev.kadr;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** Turns the pieces of a text track into subtitles. */
final class CueBuilder {
    private static final int MOST = 100_000, LONGEST = 64 << 10, ALL = 16 << 20;
    /** For pieces that do not say when they end. */
    private static final long USUAL = 5000;

    private final TextTracks.Format format;
    private final String language;
    private final Captions.Ass styles;
    private final TreeMap<Long, List<Cue>> cues = new TreeMap<>();
    private int count, size;

    /**
     * @param header of the track; for SubStation Alpha it contains the styles
     */
    CueBuilder(TextTracks.Format format, byte[] header, String language) {
        this.format = format;
        this.language = language;
        styles = new Captions.Ass();
        if (format == TextTracks.Format.ASS)
            styles.read(Arrays.asList(new String(header, StandardCharsets.UTF_8).split("\r?\n|\r")));
    }

    /**
     * @param end -1 if unknown
     */
    void add(long start, long end, byte[] data) {
        if (count >= MOST || start < 0 || data.length > LONGEST || size > ALL) return;
        size += data.length;
        byte[] text = format == TextTracks.Format.TIMED ? timed(data) : data;
        int length = text.length;
        while (length > 0 && text[length - 1] == 0) length--;
        String content = TextEncoding.decode(Arrays.copyOf(text, length), "", language);
        Cue cue =
                format == TextTracks.Format.ASS
                        ? styles.event(start, end, content)
                        : CueText.read(
                                start,
                                end,
                                content.replace("\r\n", "\n").replace('\r', '\n'),
                                new Cue.Run(""),
                                Cue.BELOW);
        if (cue == null || cue.runs().isEmpty()) return;
        List<Cue> same = cues.computeIfAbsent(start, unused -> new ArrayList<>(1));
        if (same.contains(cue)) return;
        same.add(cue);
        count++;
    }

    /** Two bytes of length, the text, then styles that do not matter here. */
    private static byte[] timed(byte[] data) {
        if (data.length < 2) return new byte[0];
        int length = Math.min((data[0] & 0xff) << 8 | data[1] & 0xff, data.length - 2);
        return Arrays.copyOfRange(data, 2, 2 + length);
    }

    Captions build() {
        List<Cue> result = new ArrayList<>(count);
        for (Map.Entry<Long, List<Cue>> each : cues.entrySet())
            for (Cue cue : each.getValue()) result.add(cue.end() >= 0 ? cue : closed(cue));
        return Captions.of(result);
    }

    private Cue closed(Cue cue) {
        Long next = cues.higherKey(cue.start());
        long end = cue.start() + USUAL;
        return new Cue(
                cue.start(), next == null ? end : Math.min(next, end), cue.runs(), cue.place());
    }
}
