package dev.kadr;

import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.MediaPlayer.ScaleType;
import org.videolan.libvlc.interfaces.IMedia;

import java.util.*;

/** Converts between LibVLC's types and those of the app. */
final class VlcMedia {
    /** LibVLC counts bytes per microsecond. */
    private static final float BITS_PER_SECOND = 8_000_000;

    /** Priorities of LibVLC: only what the user has chosen is switched on. */
    private static final int OFFERED = 2, SHOWN = 4;

    private VlcMedia() {}

    static ScaleType scale(Aspect aspect) {
        return switch (aspect) {
            // PictureView stretches what LibVLC has no type for.
            case FIT, RATIO_1_1, RATIO_21_9, CUSTOM -> ScaleType.SURFACE_BEST_FIT;
            case CROP -> ScaleType.SURFACE_FIT_SCREEN;
            case STRETCH -> ScaleType.SURFACE_FILL;
            case ORIGINAL -> ScaleType.SURFACE_ORIGINAL;
            case RATIO_16_9 -> ScaleType.SURFACE_16_9;
            case RATIO_4_3 -> ScaleType.SURFACE_4_3;
            case RATIO_16_10 -> ScaleType.SURFACE_16_10;
            case RATIO_5_4 -> ScaleType.SURFACE_5_4;
            case RATIO_2_1 -> ScaleType.SURFACE_2_1;
            case RATIO_221_1 -> ScaleType.SURFACE_221_1;
            case RATIO_235_1 -> ScaleType.SURFACE_235_1;
            case RATIO_239_1 -> ScaleType.SURFACE_239_1;
        };
    }

    /** All are offered, the first one is shown. */
    static List<IMedia.Slave> subtitles(List<String> addresses) {
        List<IMedia.Slave> result = new ArrayList<>();
        for (String address : addresses)
            result.add(
                    new IMedia.Slave(
                            IMedia.Slave.Type.Subtitle,
                            result.isEmpty() ? SHOWN : OFFERED,
                            address));
        return result;
    }

    static MediaPlayer.Equalizer equalizer(Equalizer value) {
        MediaPlayer.Equalizer result = MediaPlayer.Equalizer.create();
        result.setPreAmp(value.preamp());
        for (int i = 0; i < Equalizer.BANDS; i++) result.setAmp(i, value.bands().get(i));
        return result;
    }

    static List<Equalizer.Preset> presets() {
        List<Equalizer.Preset> result = new ArrayList<>();
        for (int i = 0; i < MediaPlayer.Equalizer.getPresetCount(); i++) {
            MediaPlayer.Equalizer preset = MediaPlayer.Equalizer.createFromPreset(i);
            List<Float> bands = new ArrayList<>();
            for (int band = 0; band < Equalizer.BANDS; band++) bands.add(preset.getAmp(band));
            result.add(
                    new Equalizer.Preset(
                            MediaPlayer.Equalizer.getPresetName(i),
                            new Equalizer(preset.getPreAmp(), bands)));
        }
        return result;
    }

    static List<Float> frequencies() {
        List<Float> result = new ArrayList<>();
        for (int i = 0; i < MediaPlayer.Equalizer.getBandCount(); i++)
            result.add(MediaPlayer.Equalizer.getBandFrequency(i));
        return result;
    }

    static List<Chapter> chapters(MediaPlayer.Chapter[] chapters) {
        List<Chapter> result = new ArrayList<>();
        if (chapters != null)
            for (var chapter : chapters)
                result.add(new Chapter(chapter.name, chapter.timeOffset, chapter.duration));
        return result;
    }

    static List<Track> tracks(
            Track.Kind kind, MediaPlayer.TrackDescription[] names, IMedia media) {
        List<Track> result = new ArrayList<>();
        if (names == null) return result;
        for (var name : names)
            if (name.id != Track.NONE) result.add(track(kind, name, details(kind, name.id, media)));
        return result;
    }

    private static IMedia.Track details(Track.Kind kind, int id, IMedia media) {
        int type =
                switch (kind) {
                    case AUDIO -> IMedia.Track.Type.Audio;
                    case VIDEO -> IMedia.Track.Type.Video;
                    case SUBTITLE -> IMedia.Track.Type.Text;
                };
        for (int i = 0; i < media.getTrackCount(); i++) {
            IMedia.Track track = media.getTrack(i);
            if (track != null && track.type == type && track.id == id) return track;
        }
        return null;
    }

    private static Track track(
            Track.Kind kind, MediaPlayer.TrackDescription name, IMedia.Track details) {
        if (details == null) return new Track(kind, name.id, name.name);
        int channels = 0, rate = 0, width = 0, height = 0;
        float frames = 0;
        if (details instanceof IMedia.AudioTrack audio) {
            channels = audio.channels;
            rate = audio.rate;
        } else if (details instanceof IMedia.VideoTrack video) {
            width = video.width;
            height = video.height;
            if (video.frameRateDen > 0) frames = (float) video.frameRateNum / video.frameRateDen;
        }
        return new Track(
                kind,
                name.id,
                name.name,
                details.language,
                details.codec,
                details.bitrate,
                channels,
                rate,
                width,
                height,
                frames);
    }

    static PictureSize size(IMedia media) {
        for (int i = 0; i < media.getTrackCount(); i++)
            if (media.getTrack(i) instanceof IMedia.VideoTrack video) return size(video);
        return PictureSize.UNKNOWN;
    }

    private static PictureSize size(IMedia.VideoTrack video) {
        int width = video.width;
        if (video.sarNum > 0 && video.sarDen > 0)
            width = (int) ((long) width * video.sarNum / video.sarDen);
        // From the fourth on, LibVLC's orientations swap width and height.
        return video.orientation >= 4
                ? new PictureSize(video.height, width)
                : new PictureSize(width, video.height);
    }

    static Optional<Statistics> statistics(IMedia media) {
        IMedia.Stats stats = media.getStats();
        if (stats == null) return Optional.empty();
        return Optional.of(
                new Statistics(
                        (long) (stats.inputBitrate * BITS_PER_SECOND),
                        (long) (stats.demuxBitrate * BITS_PER_SECOND),
                        stats.decodedVideo,
                        stats.decodedAudio,
                        stats.displayedPictures,
                        stats.lostPictures,
                        stats.lostAbuffers,
                        stats.demuxCorrupted,
                        stats.demuxDiscontinuity));
    }

    static MediaInfo info(IMedia media, List<Track> tracks) {
        return new MediaInfo(
                title(media),
                media.getMeta(IMedia.Meta.Artist, true),
                media.getMeta(IMedia.Meta.NowPlaying, true),
                tracks);
    }

    /** LibVLC invents a title from the address if the media has none. */
    private static String title(IMedia media) {
        String title = media.getMeta(IMedia.Meta.Title, true);
        if (title == null || media.getUri() == null) return title;
        boolean invented =
                media.getUri().toString().contains(title) || title.startsWith("fd://");
        return invented ? "" : title;
    }
}
