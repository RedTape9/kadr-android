package dev.kadr;

import java.io.IOException;
import java.util.*;
import java.util.function.*;

/**
 * Reads subtitles that are stored as text inside Matroska, WebM and MP4 files, so that they can be
 * shown like files beside the video. Only looks at the few bytes that belong to them.
 */
public abstract class TextTracks {
    /** Access to a file that is not read from start to end. */
    public interface Source extends FileBytes.Source {}

    enum Format {
        PLAIN,
        ASS,
        /** Text of MP4 files with its length in front. */
        TIMED,
        /** Pictures and everything else that is left to the engine. */
        OTHER
    }

    /**
     * @param index place among all subtitle tracks of the file, also those that are no text
     * @param language a tag, or empty if unknown
     */
    public record Info(
            int index, String language, String name, boolean forced, boolean text, boolean styled) {
        /** Leaves the track to the engine. */
        public Info withoutText() {
            return new Info(index, language, name, forced, false, styled);
        }
    }

    /** Learns about what was found so far; false ends the search. */
    public interface Listener {
        boolean found(Captions captions);
    }

    private static final int EACH = 200;

    TextTracks() {}

    /** Null for files of another kind. */
    public static TextTracks open(Source source) throws IOException {
        FileBytes file = new FileBytes(source);
        if (file.size < 16) return null;
        if (file.number(0, 4) == Matroska.HEADER) return new Matroska(file);
        long type = file.number(4, 4);
        return type == Mp4Text.name("ftyp") || type == Mp4Text.name("moov") ? new Mp4Text(file) : null;
    }

    /** All subtitle tracks in the order of the file. */
    public abstract List<Info> infos();

    /** Whether the file says where the text of a track is, so that nobody has to search for it. */
    public abstract boolean indexed(int index) throws IOException;

    /**
     * Reads one track. Starts near the given time, because that is needed first.
     *
     * @param going false once nobody needs the result any more
     */
    public abstract void read(int index, long near, BooleanSupplier going, Listener listener)
            throws IOException;

    /** Hands over subtitles in portions. */
    static final class Collector {
        private final CueBuilder builder;
        private final Listener listener;
        private int waiting;

        Collector(CueBuilder builder, Listener listener) {
            this.builder = builder;
            this.listener = listener;
        }

        /** Returns false if nobody wants more. */
        boolean add(long start, long end, byte[] data) {
            builder.add(start, end, data);
            return ++waiting < EACH || flush();
        }

        boolean flush() {
            waiting = 0;
            return listener.found(builder.build());
        }
    }
}
