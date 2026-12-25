package dev.kadr;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Looper;
import android.util.Log;
import android.view.*;

import androidx.media3.common.*;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.*;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.analytics.PlayerId;
import androidx.media3.exoplayer.drm.*;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.mp4.PsshAtomUtil;

import java.util.*;
import java.util.function.Consumer;

/**
 * Study of ExoPlayer as a second engine, see docs/media3.md. It is not part of the app; the
 * contract shows what works. Protected streams are only opened through Android's MediaDrm.
 */
@UnstableApi
final class Media3Engine implements VideoEngine {
    private static final float DUCKED = .6f;
    private final Listener listener;
    private final Context context;
    private final ExoPlayer player;
    private final SurfaceView video;
    private Protection protection;
    String problem;
    private String type;
    private boolean open, playing, ducked;
    private int volume = 100;
    private float speed = 1, ratio;
    private Equalizer equalizer;
    private Sound sound = Sound.PLAIN;
    private Processing processing = Processing.NONE;
    private Aspect aspect = Aspect.FIT;
    private Look look = Look.PLAIN;
    private Zoom zoom = Zoom.NONE;

    Media3Engine(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        player = new ExoPlayer.Builder(context).build();
        video = new SurfaceView(context);
        player.addListener(new Events());
    }

    /**
     * For the media that is loaded next.
     *
     * @param type MIME type, or null to find it out
     */
    void protect(Protection value, String type) {
        protection = value;
        this.type = type;
    }

    private final class Events implements Player.Listener {
        @Override
        public void onIsPlayingChanged(boolean now) {
            if (!open || now == playing) return;
            playing = now;
            if (now) listener.playing();
            else if (!player.getPlayWhenReady()) listener.paused();
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            if (!open || state != Player.STATE_ENDED) return;
            playing = false;
            listener.ended();
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            problem = error.getErrorCodeName() + " " + Log.getStackTraceString(error);
            close();
            listener.failed(cause(error));
        }
    }

    private static Failure cause(PlaybackException error) {
        return switch (error.errorCode) {
            case PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> Failure.NOT_FOUND;
            case PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    error.getCause() instanceof HttpDataSource.InvalidResponseCodeException answer
                            ? Failure.fromStatus(answer.responseCode)
                            : Failure.NETWORK;
            case PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                            PlaybackException.ERROR_CODE_DRM_DISALLOWED_OPERATION,
                            PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
                            PlaybackException.ERROR_CODE_DRM_DEVICE_REVOKED ->
                    Failure.DENIED;
            case PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    Failure.NETWORK;
            default -> Failure.FORMAT;
        };
    }

    @Override
    public void load(String uri, long offset, MediaOptions options) {
        close();
        DefaultMediaSourceFactory sources =
                new DefaultMediaSourceFactory(new DefaultDataSource.Factory(context));
        if (protection != null) {
            DrmSessionManager keys = keys(protection);
            sources.setDrmSessionManagerProvider(item -> keys);
        }
        MediaItem item =
                new MediaItem.Builder().setUri(Uri.parse(uri)).setMimeType(type).build();
        protection = null;
        type = null;
        open = true;
        player.setMediaSource(sources.createMediaSource(item), offset);
        player.setPlaybackSpeed(speed);
        applyVolume();
        player.setPlayWhenReady(true);
        player.prepare();
    }

    private static DrmSessionManager keys(Protection protection) {
        boolean widevine = protection.kind() == Protection.Kind.WIDEVINE;
        MediaDrmCallback licences;
        if (protection.keys().isEmpty()) {
            HttpMediaDrmCallback server =
                    new HttpMediaDrmCallback(
                            protection.license(), new DefaultHttpDataSource.Factory());
            protection.headers().forEach(server::setKeyRequestProperty);
            licences = server;
        } else licences = new LocalMediaDrmCallback(protection.answer());
        DrmSessionManager manager =
                new DefaultDrmSessionManager.Builder()
                        .setUuidAndExoMediaDrmProvider(
                                widevine ? C.WIDEVINE_UUID : C.CLEARKEY_UUID,
                                FrameworkMediaDrm.DEFAULT_PROVIDER)
                        .build(licences);
        return protection.keys().isEmpty() ? manager : new KnownKeys(manager, protection.keyIds());
    }

    /** Streams with keys from a list seldom say themselves which ones they need. */
    private record KnownKeys(DrmSessionManager manager, UUID[] ids) implements DrmSessionManager {
        private Format complete(Format format) {
            if (format.drmInitData == null) return format;
            byte[] box = PsshAtomUtil.buildPsshAtom(C.COMMON_PSSH_UUID, ids, null);
            DrmInitData data =
                    new DrmInitData(
                            new DrmInitData.SchemeData(
                                    C.CLEARKEY_UUID, MimeTypes.VIDEO_MP4, box));
            return format.buildUpon().setDrmInitData(data).build();
        }

        public void prepare() {
            manager.prepare();
        }

        public void release() {
            manager.release();
        }

        public void setPlayer(Looper looper, PlayerId player) {
            manager.setPlayer(looper, player);
        }

        public DrmSessionReference preacquireSession(
                DrmSessionEventListener.EventDispatcher events, Format format) {
            return manager.preacquireSession(events, complete(format));
        }

        public DrmSession acquireSession(
                DrmSessionEventListener.EventDispatcher events, Format format) {
            return manager.acquireSession(events, complete(format));
        }

        public int getCryptoType(Format format) {
            return manager.getCryptoType(complete(format));
        }
    }

    @Override
    public void close() {
        open = playing = false;
        player.stop();
        player.clearMediaItems();
        player.setTrackSelectionParameters(
                new TrackSelectionParameters.Builder().setSelectUndeterminedTextLanguage(false).build());
    }

    @Override
    public void release() {
        close();
        detach();
        player.release();
    }

    @Override
    public void pause() {
        player.pause();
    }

    @Override
    public void play() {
        player.play();
    }

    @Override
    public boolean playing() {
        return open && player.isPlaying();
    }

    @Override
    public long position() {
        boolean known = open && player.getPlaybackState() >= Player.STATE_READY;
        return known ? player.getCurrentPosition() : -1;
    }

    @Override
    public long duration() {
        long length = open ? player.getDuration() : C.TIME_UNSET;
        return length == C.TIME_UNSET || player.isCurrentMediaItemLive() ? 0 : length;
    }

    @Override
    public void seek(long value) {
        if (open) player.seekTo(value);
    }

    @Override
    public void duck(boolean value) {
        ducked = value;
        applyVolume();
    }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.of(
                Capability.TRACKS, Capability.SPEED, Capability.STATISTICS);
    }

    @Override
    public boolean seekable() {
        return open && player.isCurrentMediaItemSeekable();
    }

    @Override
    public float speed() {
        return speed;
    }

    @Override
    public void speed(float value) {
        speed = Playback.speed(value);
        player.setPlaybackSpeed(speed);
    }

    @Override
    public int volume() {
        return volume;
    }

    @Override
    public void volume(int percent) {
        volume = Math.max(0, Math.min(MAX_VOLUME, percent));
        applyVolume();
    }

    /** ExoPlayer itself cannot be louder than the original. */
    private void applyVolume() {
        player.setVolume(Math.min(1, volume / 100f) * (ducked ? DUCKED : 1));
    }

    private static int type(Track.Kind kind) {
        return switch (kind) {
            case AUDIO -> C.TRACK_TYPE_AUDIO;
            case VIDEO -> C.TRACK_TYPE_VIDEO;
            case SUBTITLE -> C.TRACK_TYPE_TEXT;
        };
    }

    private List<Tracks.Group> groups(Track.Kind kind) {
        List<Tracks.Group> result = new ArrayList<>();
        if (open)
            for (Tracks.Group group : player.getCurrentTracks().getGroups())
                if (group.getType() == type(kind)) result.add(group);
        return result;
    }

    /** One per group; the qualities within are left to ExoPlayer. */
    @Override
    public List<Track> tracks(Track.Kind kind) {
        List<Track> result = new ArrayList<>();
        for (Tracks.Group group : groups(kind)) {
            Format format = group.getTrackFormat(0);
            result.add(
                    new Track(
                            kind,
                            result.size(),
                            format.label,
                            format.language,
                            format.sampleMimeType,
                            Math.max(0, format.bitrate),
                            Math.max(0, format.channelCount),
                            Math.max(0, format.sampleRate),
                            Math.max(0, format.width),
                            Math.max(0, format.height),
                            Math.max(0, format.frameRate)));
        }
        return result;
    }

    @Override
    public int selected(Track.Kind kind) {
        List<Tracks.Group> groups = groups(kind);
        for (int i = 0; i < groups.size(); i++) if (groups.get(i).isSelected()) return i;
        return Track.NONE;
    }

    @Override
    public boolean select(Track.Kind kind, int id) {
        List<Tracks.Group> groups = groups(kind);
        if (id != Track.NONE && (id < 0 || id >= groups.size())) return false;
        var changed =
                player.getTrackSelectionParameters()
                        .buildUpon()
                        .setTrackTypeDisabled(type(kind), id == Track.NONE)
                        .clearOverridesOfType(type(kind));
        if (id != Track.NONE)
            changed.setOverrideForType(
                    new TrackSelectionOverride(groups.get(id).getMediaTrackGroup(), 0));
        player.setTrackSelectionParameters(changed.build());
        return true;
    }

    @Override
    public boolean addSubtitles(String uri) {
        return false;
    }

    @Override
    public long subtitleDelay() {
        return 0;
    }

    @Override
    public boolean subtitleDelay(long milliseconds) {
        return false;
    }

    @Override
    public long audioDelay() {
        return 0;
    }

    @Override
    public boolean audioDelay(long milliseconds) {
        return false;
    }

    @Override
    public Equalizer equalizer() {
        return equalizer;
    }

    @Override
    public void equalizer(Equalizer value) {
        equalizer = value;
    }

    @Override
    public List<Equalizer.Preset> equalizerPresets() {
        return List.of();
    }

    @Override
    public List<Float> equalizerFrequencies() {
        return List.of();
    }

    @Override
    public Sound sound() {
        return sound;
    }

    @Override
    public void sound(Sound value) {
        sound = value;
    }

    @Override
    public Processing processing() {
        return processing;
    }

    @Override
    public void processing(Processing value) {
        processing = value;
    }

    @Override
    public Aspect aspect() {
        return aspect;
    }

    @Override
    public void aspect(Aspect value) {
        aspect = value;
    }

    @Override
    public float ratio() {
        return ratio;
    }

    @Override
    public void ratio(float value) {
        ratio = value;
    }

    @Override
    public Look look() {
        return look;
    }

    @Override
    public void look(Look value) {
        look = value;
    }

    @Override
    public PictureSize size() {
        if (!open) return PictureSize.UNKNOWN;
        for (Tracks.Group group : groups(Track.Kind.VIDEO)) {
            Format format = group.getTrackFormat(0);
            if (format.width > 0 && format.height > 0)
                return new PictureSize(
                        Math.round(format.width * format.pixelWidthHeightRatio), format.height);
        }
        return PictureSize.UNKNOWN;
    }

    @Override
    public Zoom zoom() {
        return zoom;
    }

    @Override
    public void zoom(Zoom value) {
        zoom = value;
    }

    /** ExoPlayer does not read those of MKV and MP4 files. */
    @Override
    public List<Chapter> chapters() {
        return List.of();
    }

    @Override
    public int chapter() {
        return Chapter.at(chapters(), position());
    }

    @Override
    public void chapter(int index) {}

    @Override
    public Optional<Statistics> statistics() {
        if (!open) return Optional.empty();
        DecoderCounters picture = player.getVideoDecoderCounters();
        DecoderCounters sound = player.getAudioDecoderCounters();
        if (picture == null && sound == null) return Optional.empty();
        return Optional.of(
                new Statistics(
                        0,
                        0,
                        picture == null ? 0 : picture.renderedOutputBufferCount + picture.skippedOutputBufferCount,
                        sound == null ? 0 : sound.renderedOutputBufferCount,
                        picture == null ? 0 : picture.renderedOutputBufferCount,
                        picture == null ? 0 : picture.droppedBufferCount,
                        0,
                        0,
                        0));
    }

    @Override
    public int buffered() {
        if (!open) return 0;
        return player.getPlaybackState() >= Player.STATE_READY ? 100 : 0;
    }

    @Override
    public MediaInfo info() {
        List<Track> all = new ArrayList<>();
        for (Track.Kind kind : Track.Kind.values()) all.addAll(tracks(kind));
        MediaMetadata about = player.getMediaMetadata();
        return new MediaInfo(text(about.title), text(about.artist), "", open ? all : List.of());
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    @Override
    public boolean startRecording(String directory) {
        return false;
    }

    @Override
    public void stopRecording() {}

    @Override
    public boolean recording() {
        return false;
    }

    @Override
    public void attach(ViewGroup container) {
        detach();
        container.addView(video);
        player.setVideoSurfaceView(video);
    }

    @Override
    public void detach() {
        player.clearVideoSurface();
        if (video.getParent() instanceof ViewGroup parent) parent.removeView(video);
    }

    @Override
    public void detach(ViewGroup container) {
        if (video.getParent() == container) detach();
    }

    @Override
    public void resized() {}

    @Override
    public void captions(CaptionStyle style, String font) {}

    @Override
    public void capture(int width, int height, Consumer<Bitmap> result) {
        result.accept(null);
    }
}
