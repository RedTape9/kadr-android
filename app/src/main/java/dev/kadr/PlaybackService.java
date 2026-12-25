package dev.kadr;

import static android.media.session.PlaybackState.*;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.*;

public final class PlaybackService extends Service implements MediaEngine.Listener {
    private static final String CHANNEL = "playback";
    private static final int ID = 40;
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** The system may keep it long after the service has ended, so it must not hold the engine. */
    static final class Connection extends Binder {
        private final WeakReference<PlaybackService> service;

        Connection(PlaybackService service) {
            this.service = new WeakReference<>(service);
        }

        PlaybackService service() {
            return service.get();
        }
    }

    private final Connection binder = new Connection(this);
    private MediaSession media;
    private AudioFocusRequest focus;
    private PowerManager.WakeLock wake;
    private Library library;
    private Settings settings;
    private String channelName;
    private boolean foreground;
    private int ticks;
    private final ExecutorService checks = Executors.newSingleThreadExecutor();
    private NetworkMonitor network;
    private List<Object> shown = List.of();
    /** The library shows the video until the player opens again. */
    boolean mini;
    VideoEngine engine;
    Session session;
    PlaybackPreferences preferences;
    CaptionControl captions;
    Tuning tuning;
    Episodes episodes;
    final KidsMode kids = new KidsMode();
    private AudioRoute route;
    LiveTv live;
    private MultiPlayer multi;
    MediaOptions options = MediaOptions.DEFAULT;
    /** What the current video was opened with. */
    private MediaOptions opened;

    private final DecoderRescue rescue = new DecoderRescue();

    private final BroadcastReceiver unplugged =
            new BroadcastReceiver() {
                public void onReceive(Context context, Intent intent) {
                    pause();
                }
            };

    protected void attachBaseContext(Context base) {
        super.attachBaseContext(new LocalizedContext(base, () -> Language.settings(base)));
    }

    boolean background() {
        return settings.get(Preferences.BACKGROUND);
    }

    /** Decoding follows the settings and the menu. */
    private MediaOptions options() {
        MediaOptions general =
                options.withDecoder(decoder())
                        .withDeinterlace(settings.get(PicturePreferences.DEINTERLACE));
        return live.options(general);
    }

    /** What the current video would be opened with now. */
    MediaOptions opening() {
        return opened = options();
    }

    Decoder decoder() {
        boolean helped = automatic() && rescue.software(name());
        return helped ? Decoder.SOFTWARE : preferences.decoder();
    }

    /** A choice of the user is a fresh start for the hardware too. */
    void choose(Decoder decoder) {
        preferences.chooseDecoder(decoder);
        rescue.forget(null);
        reopen();
    }

    /** Addresses of live TV may be different every time. */
    private String name() {
        String uri = session.current();
        return uri == null ? null : live.name(uri);
    }

    /** Sources of live TV may need a new address for this. */
    private void reopen() {
        if (live.active()) live.restart();
        else reload();
    }

    private boolean automatic() {
        return preferences.decoder() == Decoder.AUTO;
    }

    /** Decodes in software from now on, if the hardware is to blame for the failure. */
    private boolean recover() {
        Failure failure = session.failure();
        boolean allowed = automatic() && hardware();
        if (failure == null || !rescue.failed(name(), failure, allowed)) return false;
        restart();
        return true;
    }

    private void restart() {
        Toast.makeText(this, R.string.decoder_switched, Toast.LENGTH_LONG).show();
        reopen();
        changed();
    }

    /** Some decoders do not fail but never deliver a picture. */
    private void watchPicture(long now) {
        boolean visible =
                engine.playing()
                        && engine.renderer() == null
                        && engine.selected(Track.Kind.VIDEO) != Track.NONE
                        && (mini || app().front() instanceof PlayerActivity);
        int pictures =
                engine.statistics()
                        .map(found -> found.decodedVideo() + found.displayedPictures())
                        .orElse(1);
        boolean allowed = automatic() && hardware();
        if (rescue.blind(name(), visible, pictures, engine.position(), allowed, now)) restart();
    }

    MediaOptions opened() {
        return opened;
    }

    /** Whether decoding in hardware is allowed for the current video. */
    boolean hardware() {
        MediaOptions now = options();
        return now.hardware()
                && !now.deinterlace().needsSoftware()
                && !engine.processing().needsSoftware();
    }

    private final Runnable settingsChanged =
            () -> {
                translate();
                if (session == null) return;
                session.attempts(settings.get(Preferences.RECONNECT));
                captions.restyle(false);
                delayFor(audioDevice());
                boolean reload = tuning.apply() || !options().equals(opened);
                if (reload) reload();
            };

    /** Opens the current video again at its position, because the engine needs a fresh start. */
    void reload() {
        session.reload();
    }

    /** The connected Bluetooth device or null. */
    String audioDevice() {
        return route == null ? null : route.device();
    }

    private void delayFor(String device) {
        preferences.deviceDelay(new DeviceDelays(settings).get(device));
    }

    /** The service may outlive a change of language. */
    private void translate() {
        String name = getString(R.string.playback);
        if (name.equals(channelName)) return;
        createChannel(name);
        if (engine != null) changed();
    }

    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        translate();
    }

    private void createChannel(String name) {
        channelName = name;
        getSystemService(NotificationManager.class)
                .createNotificationChannel(
                        new NotificationChannel(
                                CHANNEL, name, NotificationManager.IMPORTANCE_LOW));
    }

    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void onCreate() {
        super.onCreate();
        library = app().library;
        settings = Language.settings(this);
        settings.listen(settingsChanged);
        createChannel(getString(R.string.playback));
        wake =
                getSystemService(PowerManager.class)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Kadr:Playback");
        wake.setReferenceCounted(false);
        focus =
                new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(
                                new AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                                        .build())
                        .setOnAudioFocusChangeListener(this::focusChanged)
                        .build();
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugged, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplugged, filter);
        media = new MediaSession(this, "Kadr");
        media.setCallback(
                new MediaSession.Callback() {
                    public void onPlay() {
                        if (multi != null ? multi.paused() : session != null && !session.active())
                            toggle();
                    }

                    public void onPause() {
                        pause();
                    }

                    public void onSkipToNext() {
                        step(1);
                    }

                    public void onSkipToPrevious() {
                        step(-1);
                    }

                    public void onSeekTo(long ms) {
                        if (session != null) session.seek(ms);
                    }

                    public void onStop() {
                        stopPlayback();
                    }
                });
        media.setActive(true);
    }

    public int onStartCommand(Intent intent, int flags, int startId) {
        foreground = true;
        startForeground(ID, notification());
        String action = intent == null ? null : intent.getAction();
        if ("toggle".equals(action)) toggle();
        if ("prev".equals(action)) step(-1);
        if ("next".equals(action)) step(1);
        if ("back".equals(action)) skip(-1);
        if ("forward".equals(action)) skip(1);
        if ("stop".equals(action)) stopPlayback();
        return START_NOT_STICKY;
    }

    private Kadr app() {
        return (Kadr) getApplication();
    }

    void prepare() {
        if (engine == null) {
            Timeshift.Shifted shifted = 
                    Timeshift.create(
                            TvEngine.over(app().engines, app().televisions, this::title),
                            this,
                            this);
            engine = shifted.engine();
            preferences =
                    new PlaybackPreferences(
                            settings,
                            app().remembered,
                            new EngineTarget(engine),
                            address -> live.name(address));
            captions =
                    new CaptionControl(
                            app(), engine, preferences, address -> live.name(address));
            session =
                    new Session(
                            library,
                            new SourceEngine(
                                    engine, app().network, library, this, preferences::resumes),
                            this::requestFocus,
                            uri -> {
                                rescue.forget(live.name(uri));
                                return opened = options();
                            },
                            captions);
            live = new LiveTv(this, app().iptv, session, shifted, handler, this::changed);
            session.attempts(settings.get(Preferences.RECONNECT));
            session.allowance(kids);
            live.allowance(kids);
            episodes =
                    new Episodes(
                            settings,
                            app().seriesMarks,
                            library,
                            session,
                            engine,
                            address -> live.name(address));
            tuning = new Tuning(settings, engine);
            tuning.apply();
            route = new AudioRoute(this, handler, this::delayFor);
            network =
                    new NetworkMonitor(
                            this,
                            handler,
                            id -> session.network(id, SystemClock.elapsedRealtime()));
            handler.post(tick);
            ((Kadr) getApplication()).player = this;
        }
    }

    /** Several channels at once instead of what is playing. */
    MultiPlayer multi() {
        prepare();
        if (multi == null) {
            mini = false;
            live.stop();
            session.leave();
            engine.close();
            // There is nothing left that it could control.
            foreground = false;
            stopForeground(STOP_FOREGROUND_REMOVE);
            multi = new MultiPlayer(this, app().engines, this::requestFocus, handler);
        }
        return multi;
    }

    void endMulti() {
        if (multi == null) return;
        multi.close();
        multi = null;
        getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
    }

    /** A recording needs the connection of whatever is on. */
    void yieldTo(Recording recording) {
        if (multi != null) multi.yieldTo(recording);
        else if (live != null) live.yieldTo(recording);
    }

    private final Runnable tick =
            new Runnable() {
                public void run() {
                    session.tick(SystemClock.elapsedRealtime());
                    episodes.tick(SystemClock.elapsedRealtime());
                    live.check(SystemClock.elapsedRealtime());
                    if (app().iptv.parental.hides(session.current())) stopPlayback();
                    if (engine.playing()) {
                        preferences.playing();
                        captions.playing();
                    }
                    watchPicture(SystemClock.elapsedRealtime());
                    if (!state().equals(shown)) changed();
                    if (++ticks % 40 == 0 && engine.playing()) {
                        session.checkpoint();
                        updateState();
                        if (!wake.isHeld()) wake.acquire(60 * 60 * 1000L);
                    }
                    handler.postDelayed(this, 250);
                }
            };

    Video current() {
        return session == null ? null : library.get(session.current());
    }

    /** Whether the current video belongs to the private area. */
    boolean secret() {
        return session != null && app().privacy.secret(session.current());
    }

    /** Whether playback goes on when the screen is left, as on a TV or with a radio channel. */
    boolean continues() {
        return !secret() && (background() || engine != null && engine.renderer() != null)
                || live != null && live.radio();
    }

    private boolean idle() {
        return session == null || session.current() == null;
    }

    String title() {
        if (live != null && live.active()) return live.request().title();
        Video video = current();
        return video == null ? getString(R.string.app_name) : Texts.title(this, video);
    }

    void toggle() {
        if (multi != null) {
            multi.toggle();
            return;
        }
        if (idle()) return;
        boolean start = !session.active();
        if (start && live.continueFromArchive()) return;
        if (start && live.restricted()) return;
        if (start && live.occupied()) {
            live.restart();
            return;
        }
        session.toggle();
        if (!start) live.held();
        if (start && !session.active() && session.failure() == null)
            Toast.makeText(this, R.string.failure_audio_busy, Toast.LENGTH_LONG).show();
    }

    void pause() {
        if (multi != null) multi.pause();
        else if (session != null) session.pause();
    }

    void step(int direction) {
        if (live != null && live.active()) live.zap(direction);
        else if (!idle()) session.step(direction, false);
    }

    private void skip(int direction) {
        if (current() != null)
            session.seek(
                    Math.max(0, engine.position())
                            + direction * settings.get(Preferences.SKIP) * 1000L);
    }

    private void focusChanged(int change) {
        if (session == null) return;
        AudioFocus.Change happened =
                switch (change) {
                    case AudioManager.AUDIOFOCUS_LOSS -> AudioFocus.Change.LOST;
                    case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> AudioFocus.Change.LOST_BRIEFLY;
                    case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                            AudioFocus.Change.LOST_CAN_DUCK;
                    default -> AudioFocus.Change.GAINED;
                };
        if (multi != null) {
            multi.focus(happened);
            return;
        }
        session.focus(happened);
        changed();
    }

    private boolean requestFocus() {
        return getSystemService(AudioManager.class).requestAudioFocus(focus)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    public void playing() {
        session.playing(SystemClock.elapsedRealtime());
        live.playing(SystemClock.elapsedRealtime());
        preferences.playing();
        // What is broadcast now cannot be played faster than it arrives.
        if (live.channel() && engine.speed() != 1) engine.speed(1);
        changed();
    }

    public void paused() {
        changed();
    }

    public void ended() {
        session.completed(SystemClock.elapsedRealtime());
        live.check(SystemClock.elapsedRealtime());
        changed();
        if (session.ended() && continues() && !live.advancing()) stopPlayback();
    }

    public void failed(Failure cause) {
        String uri = session.current();
        session.failed(cause, SystemClock.elapsedRealtime());
        if (recover()) return;
        live.check(SystemClock.elapsedRealtime());
        changed();
        boolean waits = uri != null && uri.equals(session.current()) && !live.exclusive();
        if (cause == Failure.NETWORK && waits) diagnose(uri);
    }

    @Override
    public void recording(String file) {
        live.recorded(file);
        changed();
    }

    private void diagnose(String uri) {
        MediaOptions used = options();
        checks.execute(
                () -> {
                    Failure cause = SourceCheck.of(uri, used);
                    handler.post(
                            () -> {
                                session.diagnosed(uri, cause);
                                // What has run before was lost on the way, not in the decoder.
                                if (cause == Failure.FORMAT && !session.played()) recover();
                            });
                });
    }

    private List<Object> state() {
        return List.of(session.active(), session.ended(), PlaybackStatus.text(this, session));
    }

    void changed() {
        shown = state();
        if (session.active()) {
            if (!wake.isHeld()) wake.acquire(60 * 60 * 1000L);
        } else if (wake.isHeld()) wake.release();
        if (!session.needsAudio() && multi == null)
            getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
        updateState();
        if (foreground) startForeground(ID, notification());
    }

    private int playbackState() {
        if (session.failure() != null) return STATE_ERROR;
        if (!session.active()) return STATE_PAUSED;
        return engine.playing() ? STATE_PLAYING : STATE_BUFFERING;
    }

    private void updateState() {
        if (idle()) return;
        media.setMetadata(
                new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, title())
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, engine.duration())
                        .build());
        String status = PlaybackStatus.text(this, session);
        media.setPlaybackState(
                new PlaybackState.Builder()
                        .setErrorMessage(session.failure() == null ? null : status)
                        .setActions(
                                ACTION_PLAY_PAUSE
                                        | ACTION_PLAY
                                        | ACTION_PAUSE
                                        | ACTION_SEEK_TO
                                        | ACTION_SKIP_TO_NEXT
                                        | ACTION_SKIP_TO_PREVIOUS
                                        | ACTION_STOP)
                        .setState(
                                playbackState(),
                                Math.max(0, engine.position()),
                                engine.speed())
                        .build());
    }

    /** What a button outside the app has to send. */
    static PendingIntent command(Context context, String id) {
        Intent command = new Intent(context, PlaybackService.class).setAction(id);
        return PendingIntent.getService(context, 0, command, PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification.Action action(int icon, String id, int name) {
        return new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, icon),
                        getString(name),
                        command(this, id))
                .build();
    }

    private Notification notification() {
        Video video = current();
        boolean playing = session != null && session.active();
        String status = PlaybackStatus.text(this, session);
        Intent open = new Intent(this, PlayerActivity.class).setAction("resume");
        // Addresses of TV sources contain a login and stay inside the service.
        if (video != null) open.setData(Uri.parse(video.uri()));
        PendingIntent pi =
                PendingIntent.getActivity(
                        this,
                        0,
                        open,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_play)
                .setContentTitle(title())
                .setContentText(status.isEmpty() ? null : status)
                .setContentIntent(pi)
                .setOnlyAlertOnce(true)
                .setStyle(
                        new Notification.MediaStyle()
                                .setMediaSession(media.getSessionToken())
                                .setShowActionsInCompactView(0, 1, 2))
                .addAction(action(R.drawable.ic_prev, "prev", R.string.notification_previous))
                .addAction(
                        action(
                                playing ? R.drawable.ic_pause : R.drawable.ic_play,
                                "toggle",
                                playing ? R.string.pause : R.string.notification_play))
                .addAction(action(R.drawable.ic_next, "next", R.string.notification_next))
                .addAction(
                        action(
                                android.R.drawable.ic_menu_close_clear_cancel,
                                "stop",
                                R.string.notification_close))
                .build();
    }

    void stopPlayback() {
        mini = false;
        kids.stop();
        pause();
        foreground = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    public void onTaskRemoved(Intent root) {
        stopPlayback();
    }

    public void onDestroy() {
        ((Kadr) getApplication()).player = null;
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(unplugged);
        settings.unlisten(settingsChanged);
        checks.shutdownNow();
        if (network != null) network.stop();
        if (route != null) route.stop();
        endMulti();
        if (live != null) live.stop();
        if (captions != null) captions.close();
        if (session != null) session.checkpoint();
        if (engine != null) engine.release();
        if (wake.isHeld()) wake.release();
        getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
        media.release();
        super.onDestroy();
    }
}
