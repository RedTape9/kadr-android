package dev.kadr;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.ViewGroup;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.*;
import java.util.*;
import java.util.function.Function;

/** Each engine owns a LibVLC instance, so several can play at once. */
final class VlcEngine implements VideoEngine {
    private static final int DUCKED_PERCENT = 60;
    private final Context context;
    private final Listener listener;
    private LibVLC vlc;
    private MediaPlayer player;
    private MediaOptions.Deinterlace deinterlace;
    private ParcelFileDescriptor file;
    private ViewGroup container;
    private VLCVideoLayout video;
    private boolean open, stream, recording, ducked;
    private long offset, length;
    private float speed = 1, zoom = 1;
    private int volume = 100;
    private Equalizer equalizer;
    private Aspect aspect = Aspect.FIT;
    private Access access = Access.NONE;
    private final VlcRenderers renderers;

    VlcEngine(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        renderers = new VlcRenderers(context);
        create(MediaOptions.DEFAULT.deinterlace());
    }

    private void create(MediaOptions.Deinterlace deinterlace) {
        this.deinterlace = deinterlace;
        vlc = new LibVLC(context, VlcOptions.withRenderers(VlcOptions.instance(deinterlace)));
        player = new MediaPlayer(vlc);
        renderers.use(player);
    }

    /** Deinterlacing can only be chosen for a whole instance. */
    private void recreate(MediaOptions.Deinterlace deinterlace) {
        ViewGroup target = container;
        detach();
        player.release();
        vlc.release();
        create(deinterlace);
        if (equalizer != null) player.setEqualizer(VlcMedia.equalizer(equalizer));
        if (target != null) attach(target);
    }

    @Override
    public void attach(ViewGroup container) {
        detach();
        this.container = container;
        video = new VLCVideoLayout(container.getContext());
        container.addView(video);
        player.attachViews(video, null, true, false);
        if (player.hasMedia()) player.setVideoTrackEnabled(true);
        applyPicture();
    }

    @Override
    public void detach() {
        if (container == null) return;
        // Another device goes on showing it.
        if (player.hasMedia() && renderer() == null) player.setVideoTrackEnabled(false);
        player.detachViews();
        container.removeView(video);
        container = null;
        video = null;
    }

    @Override
    public void resized() {
        player.updateVideoSurfaces();
    }

    private void applyPicture() {
        if (video == null) return;
        player.setVideoScale(VlcMedia.scale(aspect));
        video.setScaleX(zoom);
        video.setScaleY(zoom);
    }

    @Override
    public void access(Access access) {
        this.access = access;
    }

    @Override
    public void load(String source, long start, MediaOptions options) {
        close();
        Access access = this.access;
        this.access = Access.NONE;
        renderers.use(player);
        offset = start;
        stream = Protocols.network(source);
        if (stream && !Protocols.playable(source)) {
            fail(Failure.PROTOCOL);
            return;
        }
        if (options.deinterlace() != deinterlace) recreate(options.deinterlace());
        try {
            Media media = media(Uri.parse(source));
            try {
                VlcOptions.media(options).forEach(media::addOption);
                VlcOptions.login(source, access.login()).forEach(media::addOption);
                VlcMedia.subtitles(access.subtitles()).forEach(media::addSlave);
                media.setHWDecoderEnabled(VlcOptions.hardware(options), false);
                player.setMedia(media);
            } finally {
                media.release();
            }
            player.setEventListener(this::handle);
            player.play();
        } catch (SecurityException denied) {
            fail(Failure.DENIED);
        } catch (IOException missing) {
            fail(Failure.NOT_FOUND);
        } catch (RuntimeException unusable) {
            fail(Failure.FORMAT);
        }
    }

    private Media media(Uri uri) throws IOException {
        if (stream) return new Media(vlc, uri);
        if (!"content".equals(uri.getScheme())) throw new IOException("Unsupported address");
        file = context.getContentResolver().openFileDescriptor(uri, "r");
        if (file == null) throw new FileNotFoundException();
        return new Media(vlc, file.getFileDescriptor());
    }

    private void handle(MediaPlayer.Event event) {
        switch (event.type) {
            case MediaPlayer.Event.Playing -> {
                open = true;
                startAtOffset();
                player.setRate(speed);
                applyVolume();
                listener.playing();
            }
            case MediaPlayer.Event.Paused -> listener.paused();
            case MediaPlayer.Event.EndReached -> listener.ended();
            case MediaPlayer.Event.EncounteredError ->
                    fail(stream ? Failure.NETWORK : Failure.FORMAT);
            case MediaPlayer.Event.LengthChanged -> length = event.getLengthChanged();
            case MediaPlayer.Event.SeekableChanged -> {
                if (open) startAtOffset();
            }
            case MediaPlayer.Event.ESSelected -> {
                // The audio output only exists from here on.
                if (event.getEsChangedType() == IMedia.Track.Type.Audio) applyVolume();
            }
            case MediaPlayer.Event.RecordChanged -> {
                recording = event.getRecording();
                if (recording) listener.recording(null);
                else if (event.getRecordPath() != null) listener.recording(event.getRecordPath());
            }
            default -> {}
        }
    }

    private void startAtOffset() {
        if (offset <= 0 || !player.isSeekable()) return;
        player.setTime(offset);
        offset = 0;
    }

    private void fail(Failure cause) {
        close();
        listener.failed(cause);
    }

    private void close() {
        player.setEventListener(null);
        if (player.hasMedia()) player.stop();
        open = recording = false;
        offset = length = 0;
        if (file == null) return;
        try {
            file.close();
        } catch (IOException ignored) {
            // Nothing is read from it any more.
        }
        file = null;
    }

    @Override
    public void release() {
        close();
        detach();
        renderers.release();
        player.release();
        vlc.release();
    }

    @Override
    public void play() {
        player.play();
    }

    @Override
    public void pause() {
        player.pause();
    }

    @Override
    public boolean playing() {
        return open && player.isPlaying();
    }

    @Override
    public long position() {
        return open ? player.getTime() : -1;
    }

    @Override
    public long duration() {
        return open ? Math.max(length, player.getLength()) : 0;
    }

    @Override
    public boolean seekable() {
        return open && player.isSeekable();
    }

    @Override
    public void seek(long value) {
        if (seekable()) player.setTime(value);
    }

    @Override
    public Set<Capability> capabilities() {
        return EnumSet.allOf(Capability.class);
    }

    @Override
    public void findRenderers(boolean wanted) {
        if (wanted) renderers.start();
        else renderers.stop();
    }

    @Override
    public List<Renderer> renderers() {
        return renderers.found();
    }

    @Override
    public Renderer renderer() {
        return renderers.chosen();
    }

    @Override
    public void renderer(Renderer value) {
        renderers.choose(value);
    }

    @Override
    public float speed() {
        return speed;
    }

    @Override
    public void speed(float value) {
        speed = Playback.speed(value);
        player.setRate(speed);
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

    @Override
    public void duck(boolean value) {
        if (ducked == value) return;
        ducked = value;
        applyVolume();
    }

    private void applyVolume() {
        player.setVolume(ducked ? volume * DUCKED_PERCENT / 100 : volume);
    }

    @Override
    public List<Track> tracks(Track.Kind kind) {
        if (!open) return List.of();
        MediaPlayer.TrackDescription[] names =
                switch (kind) {
                    case AUDIO -> player.getAudioTracks();
                    case VIDEO -> player.getVideoTracks();
                    case SUBTITLE -> player.getSpuTracks();
                };
        return read(media -> VlcMedia.tracks(kind, names, media), List.of());
    }

    @Override
    public int selected(Track.Kind kind) {
        if (!open) return Track.NONE;
        return switch (kind) {
            case AUDIO -> player.getAudioTrack();
            case VIDEO -> player.getVideoTrack();
            case SUBTITLE -> player.getSpuTrack();
        };
    }

    @Override
    public boolean select(Track.Kind kind, int id) {
        if (!open) return false;
        return switch (kind) {
            case AUDIO -> player.setAudioTrack(id);
            case VIDEO -> player.setVideoTrack(id);
            case SUBTITLE -> player.setSpuTrack(id);
        };
    }

    @Override
    public boolean addSubtitles(String uri) {
        return open && player.addSlave(IMedia.Slave.Type.Subtitle, Uri.parse(uri), true);
    }

    @Override
    public long subtitleDelay() {
        return open ? player.getSpuDelay() / 1000 : 0;
    }

    @Override
    public boolean subtitleDelay(long milliseconds) {
        return open && player.setSpuDelay(milliseconds * 1000);
    }

    @Override
    public long audioDelay() {
        return open ? player.getAudioDelay() / 1000 : 0;
    }

    @Override
    public boolean audioDelay(long milliseconds) {
        return open && player.setAudioDelay(milliseconds * 1000);
    }

    @Override
    public Equalizer equalizer() {
        return equalizer;
    }

    @Override
    public void equalizer(Equalizer value) {
        equalizer = value;
        player.setEqualizer(value == null ? null : VlcMedia.equalizer(value));
    }

    @Override
    public List<Equalizer.Preset> equalizerPresets() {
        return VlcMedia.presets();
    }

    @Override
    public List<Float> equalizerFrequencies() {
        return VlcMedia.frequencies();
    }

    @Override
    public Aspect aspect() {
        return aspect;
    }

    @Override
    public void aspect(Aspect value) {
        aspect = value;
        applyPicture();
    }

    @Override
    public float zoom() {
        return zoom;
    }

    @Override
    public void zoom(float factor) {
        zoom = Math.max(1, Math.min(MAX_ZOOM, factor));
        applyPicture();
    }

    @Override
    public List<Chapter> chapters() {
        return open ? VlcMedia.chapters(player.getChapters(-1)) : List.of();
    }

    @Override
    public int chapter() {
        return open ? player.getChapter() : -1;
    }

    @Override
    public void chapter(int index) {
        if (open) player.setChapter(index);
    }

    @Override
    public Optional<Statistics> statistics() {
        return read(VlcMedia::statistics, Optional.empty());
    }

    @Override
    public MediaInfo info() {
        List<Track> tracks = new ArrayList<>();
        for (Track.Kind kind : Track.Kind.values()) tracks.addAll(tracks(kind));
        return read(media -> VlcMedia.info(media, tracks), new MediaInfo("", "", "", tracks));
    }

    private <T> T read(Function<IMedia, T> reader, T fallback) {
        IMedia media = open ? player.getMedia() : null;
        if (media == null) return fallback;
        try {
            return reader.apply(media);
        } finally {
            media.release();
        }
    }

    @Override
    public boolean startRecording(String directory) {
        return open && !recording && player.record(directory);
    }

    @Override
    public void stopRecording() {
        if (recording) player.record(null);
    }

    @Override
    public boolean recording() {
        return recording;
    }
}
