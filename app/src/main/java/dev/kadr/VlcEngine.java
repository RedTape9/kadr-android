package dev.kadr;

import android.content.Context;
import android.graphics.*;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.view.*;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;
import org.videolan.libvlc.util.VLCVideoLayout;

import java.io.*;
import java.util.*;
import java.util.function.*;

/** Each engine owns a LibVLC instance, so several can play at once. */
final class VlcEngine implements VideoEngine {
    private static final Set<Capability> LOCAL =
            EnumSet.of(
                    Capability.EXTERNAL_SUBTITLES,
                    Capability.SUBTITLE_DELAY,
                    Capability.EQUALIZER,
                    Capability.VOLUME_BOOST,
                    Capability.SOUND,
                    Capability.PROCESSING,
                    Capability.ASPECT,
                    Capability.ZOOM,
                    Capability.LOOK);
    private static final int DUCKED_PERCENT = 60;
    private final Context context;
    private final Listener listener;
    private LibVLC vlc;
    private MediaPlayer player;
    private final int audioSession;
    private final SoundEffects effects;
    private List<String> instance;
    private ParcelFileDescriptor file;
    private ViewGroup container;
    private VLCVideoLayout video;
    private PictureView picture;
    private boolean open, stream, recording, ducked;
    private long offset, length;
    private float speed = 1;
    private Zoom zoom = Zoom.NONE;
    private int volume = 100, buffered;
    private Equalizer equalizer;
    private Processing processing = Processing.NONE;
    private Aspect aspect = Aspect.FIT;
    private List<String> captions = List.of();
    private Look look = Look.PLAIN;
    private float ratio;
    private boolean texture;
    private Access access = Access.NONE;
    private final VlcRenderers renderers;

    VlcEngine(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        renderers = new VlcRenderers(context);
        int session = context.getSystemService(AudioManager.class).generateAudioSessionId();
        audioSession = Math.max(0, session);
        effects = new SoundEffects(audioSession);
        create(instance(MediaOptions.DEFAULT));
    }

    private List<String> instance(MediaOptions options) {
        List<String> result =
                VlcOptions.instance(options.deinterlace(), processing, audioSession);
        result.addAll(captions);
        return result;
    }

    private void create(List<String> options) {
        instance = options;
        vlc = new LibVLC(context, VlcOptions.withRenderers(options));
        player = new MediaPlayer(vlc);
        // The orientation of the screen says nothing about a small or turned picture.
        player.setUseOrientationFromBounds(true);
        renderers.use(player);
    }

    /** Filters and the look of subtitles can only be chosen for a whole instance. */
    private void recreate(List<String> options) {
        ViewGroup target = container;
        detach();
        player.release();
        vlc.release();
        create(options);
        if (equalizer != null) player.setEqualizer(VlcMedia.equalizer(equalizer));
        if (target != null) attach(target);
    }

    @Override
    public void attach(ViewGroup container) {
        detach();
        this.container = container;
        video = new VLCVideoLayout(container.getContext());
        picture = new PictureView(container.getContext(), video);
        container.addView(picture);
        texture = look.needsTexture();
        // LibVLC's helper has no view for subtitles above a TextureView.
        TextureSurface subtitles = texture ? new TextureSurface(video.getContext()) : null;
        if (texture) player.getVLCVout().setSubtitlesView(subtitles);
        player.attachViews(video, null, !texture, texture);
        if (texture && pictureTexture() instanceof TextureView below) subtitles.above(below);
        if (player.hasMedia()) player.setVideoTrackEnabled(true);
        applyPicture();
    }

    @Override
    public Surface surface() {
        if (video == null || texture) return null;
        View view = video.findViewById(org.videolan.R.id.surface_video);
        return view instanceof SurfaceView picture ? picture.getHolder().getSurface() : null;
    }

    private View pictureTexture() {
        return video == null ? null : video.findViewById(org.videolan.R.id.texture_video);
    }

    @Override
    public void detach() {
        if (container == null) return;
        // Another device goes on showing it.
        if (player.hasMedia() && renderer() == null) player.setVideoTrackEnabled(false);
        player.detachViews();
        container.removeView(picture);
        container = null;
        picture = null;
        video = null;
    }

    @Override
    public void detach(ViewGroup container) {
        if (this.container == container) detach();
    }

    @Override
    public void resized() {
        player.updateVideoSurfaces();
    }

    private void applyPicture() {
        if (video == null) return;
        player.setVideoScale(VlcMedia.scale(aspect));
        picture.show(look.rotation(), wantedRatio(), zoom, size());
        if (pictureTexture() instanceof TextureView view) {
            view.setScaleX(look.mirrored() ? -1 : 1);
            Paint paint = null;
            if (look.coloured()) {
                paint = new Paint();
                paint.setColorFilter(new ColorMatrixColorFilter(look.matrix()));
            }
            view.setLayerPaint(paint);
        }
    }

    /** 0 where LibVLC does it. */
    private float wantedRatio() {
        return switch (aspect) {
            case RATIO_1_1, RATIO_21_9 -> aspect.ratio();
            case CUSTOM -> ratio;
            default -> 0;
        };
    }

    @Override
    public void capture(int width, int height, Consumer<Bitmap> result) {
        View view = texture ? pictureTexture() : null;
        if (video != null && !texture) view = video.findViewById(org.videolan.R.id.surface_video);
        FrameGrabber.grab(view, width, height, new Handler(Looper.getMainLooper()), result);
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
        if (!instance(options).equals(instance)) recreate(instance(options));
        player.setAudioDigitalOutputEnabled(processing.passthrough());
        try {
            Media media = media(Uri.parse(source));
            try {
                VlcOptions.media(options).forEach(media::addOption);
                VlcOptions.login(source, access.login()).forEach(media::addOption);
                VlcMedia.subtitles(access.subtitles()).forEach(media::addSlave);
                boolean hardware =
                        VlcOptions.hardware(options) && !processing.needsSoftware();
                media.setHWDecoderEnabled(hardware, hardware && options.strict());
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
            case MediaPlayer.Event.Buffering ->
                    buffered = Math.max(0, Math.min(100, Math.round(event.getBuffering())));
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
                else applyPicture();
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

    @Override
    public void close() {
        player.setEventListener(null);
        if (player.hasMedia()) player.stop();
        open = recording = false;
        offset = length = 0;
        buffered = 0;
        if (file == null) return;
        try {
            file.close();
        } catch (IOException ignored) {
            // Nothing is read from it any more.
        }
        file = null;
    }

    @Override
    public void unload() {
        close();
    }

    @Override
    public void release() {
        close();
        detach();
        renderers.release();
        effects.release();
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
        Set<Capability> all = EnumSet.allOf(Capability.class);
        if (!effects.available()) all.remove(Capability.SOUND);
        // The stream leaves before any of this happens, and subtitles do not go along.
        if (renderer() != null) all.removeAll(LOCAL);
        return all;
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
    public void captions(CaptionStyle style, String encoding) {
        captions = VlcOptions.captions(style, encoding);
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
    public Sound sound() {
        return effects.sound();
    }

    @Override
    public void sound(Sound value) {
        effects.sound(value);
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
        applyPicture();
    }

    @Override
    public float ratio() {
        return ratio;
    }

    @Override
    public void ratio(float value) {
        ratio = value;
        applyPicture();
    }

    @Override
    public Look look() {
        return look;
    }

    @Override
    public void look(Look value) {
        look = value;
        // Once there is a TextureView it stays, so that sliders can pass zero without flickering.
        if (container != null && look.needsTexture() && !texture) attach(container);
        else applyPicture();
    }

    @Override
    public PictureSize size() {
        return read(VlcMedia::size, PictureSize.UNKNOWN);
    }

    @Override
    public Zoom zoom() {
        return zoom;
    }

    @Override
    public void zoom(Zoom value) {
        zoom = value;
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
    public int buffered() {
        return buffered;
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
