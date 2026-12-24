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

import java.util.*;

public final class PlaybackService extends Service implements VlcEngine.Events {
    private static final String CHANNEL = "playback";
    private static final int ID = 40;
    private final Handler handler = new Handler(Looper.getMainLooper());

    final class Connection extends Binder {
        PlaybackService service() {
            return PlaybackService.this;
        }
    }

    private final Connection binder = new Connection();
    private MediaSession media;
    private AudioFocusRequest focus;
    private PowerManager.WakeLock wake;
    private Library library;
    private Settings settings;
    private String channelName;
    private boolean foreground;
    private int ticks;
    VlcEngine engine;
    Session session;
    PlaybackPreferences preferences;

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

    /** The service may outlive a change of language. */
    private final Runnable translate =
            () -> {
                String name = getString(R.string.playback);
                if (name.equals(channelName)) return;
                createChannel(name);
                if (engine != null) changed();
            };

    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        translate.run();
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
        library = ((Kadr) getApplication()).library;
        settings = Language.settings(this);
        settings.listen(translate);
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
                        .setOnAudioFocusChangeListener(
                                change -> {
                                    if (change < 0) pause();
                                })
                        .build();
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(unplugged, filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(unplugged, filter);
        media = new MediaSession(this, "Kadr");
        media.setCallback(
                new MediaSession.Callback() {
                    public void onPlay() {
                        if (engine != null && !engine.playing()) toggle();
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
        if ("stop".equals(action)) stopPlayback();
        return START_NOT_STICKY;
    }

    void prepare() {
        if (engine == null) {
            engine = new VlcEngine(this, this);
            preferences =
                    new PlaybackPreferences(
                            settings, ((Kadr) getApplication()).remembered, new VlcTarget(engine));
            session = new Session(library, engine, preferences);
            handler.post(tick);
        }
    }

    private final Runnable tick =
            new Runnable() {
                public void run() {
                    session.tick(SystemClock.elapsedRealtime());
                    if (engine.playing()) preferences.playing();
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

    void toggle() {
        if (current() == null) return;
        if (engine.failed) session.select(session.current());
        else session.toggle();
    }

    void pause() {
        if (session != null) session.pause();
    }

    void step(int direction) {
        if (current() != null) session.step(direction, false);
    }

    public boolean requestFocus() {
        return getSystemService(AudioManager.class).requestAudioFocus(focus)
                == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }

    public void complete() {
        session.step(1, true);
        changed();
        if (session.ended() && background()) stopPlayback();
    }

    public void failure() {
        Toast.makeText(
                        this,
                        R.string.playback_failed,
                        Toast.LENGTH_LONG)
                .show();
        changed();
    }

    public void changed() {
        if (engine.playing() && !session.ended()) {
            if (!wake.isHeld()) wake.acquire(60 * 60 * 1000L);
        } else {
            if (wake.isHeld()) wake.release();
            getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
        }
        updateState();
        if (foreground) startForeground(ID, notification());
    }

    private void updateState() {
        Video video = current();
        if (video == null) return;
        media.setMetadata(
                new MediaMetadata.Builder()
                        .putString(MediaMetadata.METADATA_KEY_TITLE, Texts.title(this, video))
                        .putLong(MediaMetadata.METADATA_KEY_DURATION, engine.duration())
                        .build());
        media.setPlaybackState(
                new PlaybackState.Builder()
                        .setActions(
                                ACTION_PLAY_PAUSE
                                        | ACTION_PLAY
                                        | ACTION_PAUSE
                                        | ACTION_SEEK_TO
                                        | ACTION_SKIP_TO_NEXT
                                        | ACTION_SKIP_TO_PREVIOUS
                                        | ACTION_STOP)
                        .setState(
                                engine.playing() ? STATE_PLAYING : STATE_PAUSED,
                                Math.max(0, engine.position()),
                                engine.speed)
                        .build());
    }

    private Notification.Action action(int icon, String id, int name) {
        Intent command = new Intent(this, PlaybackService.class).setAction(id);
        PendingIntent pi = PendingIntent.getService(this, 0, command, PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, icon),
                        getString(name),
                        pi)
                .build();
    }

    private Notification notification() {
        Video video = current();
        boolean playing = engine != null && engine.playing();
        Intent open = new Intent(this, PlayerActivity.class).setAction("resume");
        if (video != null) open.setData(Uri.parse(video.uri()));
        PendingIntent pi =
                PendingIntent.getActivity(
                        this,
                        0,
                        open,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_play)
                .setContentTitle(
                        video == null
                                ? getString(R.string.app_name)
                                : Texts.title(this, video))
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
        pause();
        foreground = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    public void onTaskRemoved(Intent root) {
        stopPlayback();
    }

    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        unregisterReceiver(unplugged);
        settings.unlisten(translate);
        if (session != null) session.checkpoint();
        if (engine != null) engine.release();
        if (wake.isHeld()) wake.release();
        getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
        media.release();
        super.onDestroy();
    }
}
