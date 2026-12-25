package dev.kadr;

import android.content.Context;
import android.media.*;
import android.net.Uri;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Copies a part of a video into a new file without encoding it again. Blocks. */
final class ClipExporter implements Closeable {
    private static final int BUFFER = 4 * 1024 * 1024;
    /** Frames are not stored in the order they are shown. */
    private static final long REORDERED = 1_000_000;

    private final MediaExtractor source = new MediaExtractor();
    private final ClipFormat format;

    ClipExporter(Context context, Uri uri) throws IOException {
        try {
            source.setDataSource(context, uri, null);
            List<String> mimes = new ArrayList<>();
            for (int i = 0; i < source.getTrackCount(); i++) {
                String mime = source.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                mimes.add(mime == null ? "" : mime);
            }
            format = ClipFormat.of(mimes);
        } catch (IOException | RuntimeException unreadable) {
            source.release();
            throw unreadable;
        }
    }

    /** Null if Android cannot copy this video. */
    ClipFormat format() {
        return format;
    }

    /**
     * Begins at the last keyframe before the start.
     *
     * @param start in milliseconds
     * @param end in milliseconds
     */
    void write(FileDescriptor target, long start, long end) throws IOException {
        boolean webm = format.container() == ClipFormat.Container.WEBM;
        MediaMuxer clip =
                new MediaMuxer(
                        target,
                        webm
                                ? MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM
                                : MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        try {
            Map<Integer, Integer> tracks = new HashMap<>();
            int size = BUFFER;
            for (int track : format.tracks()) {
                MediaFormat details = source.getTrackFormat(track);
                source.selectTrack(track);
                tracks.put(track, clip.addTrack(details));
                if (details.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE))
                    size = Math.max(size, details.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                if (details.containsKey(MediaFormat.KEY_ROTATION) && !webm)
                    clip.setOrientationHint(details.getInteger(MediaFormat.KEY_ROTATION));
            }
            clip.start();
            copy(clip, tracks, ByteBuffer.allocate(size), start * 1000, end * 1000);
            clip.stop();
        } catch (IllegalStateException | IllegalArgumentException refused) {
            throw new IOException(refused);
        } finally {
            clip.release();
        }
    }

    private void copy(
            MediaMuxer clip, Map<Integer, Integer> tracks, ByteBuffer data, long start, long end)
            throws IOException {
        source.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        long first = source.getSampleTime();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            if (Thread.interrupted()) throw new InterruptedIOException();
            data.clear();
            int size = source.readSampleData(data, 0);
            long time = source.getSampleTime();
            if (size < 0 || time > end + REORDERED) return;
            Integer track = tracks.get(source.getSampleTrackIndex());
            if (track != null && time >= first && time <= end) {
                boolean key = (source.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0;
                info.set(0, size, time - first, key ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                clip.writeSampleData(track, data, info);
            }
            source.advance();
        }
    }

    @Override
    public void close() {
        source.release();
    }
}
