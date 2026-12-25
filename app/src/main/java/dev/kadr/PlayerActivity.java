package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;

public final class PlayerActivity extends Screen {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout stage, surface, controls;
    private LinearLayout transport, timeline, footer;
    private PlayerNotice notice;
    private ImageButton play, unlock;
    private TextView title, position, duration, speed, feedback;
    private SeekBar seek;
    private SkipButton[] skips;
    private boolean locked, bound, started, dragging, restored, pending = true;
    private PlayerMenus menus;
    private CaptionMenu captions;
    CaptionView subtitles;
    PlayerPanel panel;
    private LiveLayer layer;
    PlaybackService service;

    private final ServiceConnection connection =
            new ServiceConnection() {
                public void onServiceConnected(ComponentName name, IBinder binder) {
                    if (!(binder instanceof PlaybackService.Connection local) || isFinishing())
                        return;
                    service = local.service();
                    service.prepare();
                    if (started) connect();
                }

                public void onServiceDisconnected(ComponentName name) {
                    service = null;
                    finish();
                }
            };

    protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean live = LiveLayer.wanted(getIntent());
        if (getIntent().getData() == null && !live && !resuming()) {
            finish();
            return;
        }
        restored = state != null;
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        stage = new GestureSurface(this);
        stage.setBackgroundColor(0xff000000);
        surface = new FrameLayout(this);
        stage.addView(surface);
        subtitles = new CaptionView(this);
        stage.addView(subtitles);
        controls = new FrameLayout(this);
        controls.setBackgroundColor(0x55000000);
        safeArea(controls);
        stage.addView(controls);
        menus = new PlayerMenus(this);
        captions = new CaptionMenu(this);
        buildControls();
        layer = new LiveLayer(this, menus, stage, controls);
        notice = new PlayerNotice(this, stage);
        panel = new PlayerPanel(this);
        stage.addView(panel);
        feedback = heading("", 16);
        pad(feedback, 18, 12);
        feedback.setBackground(tile(0xdf202527, 15));
        feedback.setVisibility(View.GONE);
        stage.addView(
                feedback, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        unlock = icon(R.drawable.ic_unlock, R.string.unlock, () -> lock(false));
        unlock.setBackground(tile(PANEL, 30));
        unlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.END | Gravity.CENTER_VERTICAL);
        lp.setMarginEnd(dp(18));
        stage.addView(unlock, lp);
        stage.setOnClickListener(v -> tap());
        stage.setContentDescription(getString(R.string.toggle_controls));
        setContentView(stage);
        immersive();
        bound = bindService(new Intent(this, PlaybackService.class), connection, BIND_AUTO_CREATE);
    }

    private void connect() {
        app().library
                .whenReady(
                        () -> {
                            if (started && service != null) startSession();
                        });
    }

    private void startSession() {
        service.engine.attach(surface);
        subtitles.follow(service.captions);
        if (!pending) return;
        pending = false;
        String uri = getIntent().getDataString();
        Session session = service.session;
        boolean resume = restored || resuming();
        if (LiveLayer.wanted(getIntent())) {
            if (!restored || !service.live.active()) layer.start();
        } else if (uri == null) {
            // The notification outlived the channel it belonged to.
            if (session.current() == null) {
                finish();
                return;
            }
        } else if (!resume || session.current() == null) {
            service.live.stop();
            if (app().library.get(uri) == null) app().library.visit(java.util.Map.of(uri, ""));
            session.start(app().queue, uri);
        }
        startForegroundService(new Intent(this, PlaybackService.class));
        render();
        hideLater();
    }

    private boolean resuming() {
        return "resume".equals(getIntent().getAction());
    }

    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        pending = true;
        restored = false;
        if (started && service != null) connect();
    }

    protected void onStart() {
        super.onStart();
        started = true;
        if (service != null) connect();
        handler.post(update);
    }

    protected void onResume() {
        super.onResume();
        if (skips != null) for (SkipButton skip : skips) skip.refresh();
    }

    protected void onStop() {
        started = false;
        handler.removeCallbacks(update);
        if (service != null) {
            if (!service.continues()) service.pause();
            service.engine.detach();
            subtitles.follow(null);
            if (isFinishing() && (!service.continues() || !service.session.needsAudio()))
                service.stopPlayback();
        }
        super.onStop();
    }

    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        menus.close();
        if (captions != null) captions.close();
        if (bound) unbindService(connection);
        super.onDestroy();
    }

    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (ready()) service.engine.resized();
    }

    public void onPictureInPictureModeChanged(boolean pip, Configuration config) {
        super.onPictureInPictureModeChanged(pip, config);
        controls.setVisibility(pip ? View.GONE : View.VISIBLE);
        if (pip) layer.back();
        if (pip) panel.close();
        unlock.setVisibility(View.GONE);
        locked = false;
        if (!pip) {
            immersive();
            hideLater();
        }
    }

    private void pip() {
        if (!getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
                || !enterPictureInPictureMode(new PictureInPictureParams.Builder().build()))
            toast(R.string.picture_in_picture_unavailable);
    }

    private void immersive() {
        getWindow()
                .getDecorView()
                .setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void rotate() {
        boolean portrait =
                getResources().getConfiguration().orientation == Configuration.ORIENTATION_PORTRAIT;
        setRequestedOrientation(
                portrait
                        ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        : ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
    }

    boolean ready() {
        return service != null && service.session.current() != null;
    }

    /** The layer for channels and films of TV sources, or null while something else is on. */
    LiveLayer live() {
        return service != null && service.live.active() ? layer : null;
    }

    boolean locked() {
        return locked;
    }

    private void lock(boolean value) {
        locked = value;
        unlock.setVisibility(value ? View.VISIBLE : View.GONE);
        controls.setVisibility(value ? View.GONE : View.VISIBLE);
        hideLater();
    }

    /** The controls make room for a panel. */
    void panelChanged() {
        controls.setVisibility(panel.open() || locked ? View.GONE : View.VISIBLE);
        if (!panel.open()) captions.closed();
        hideLater();
    }

    void tap() {
        if (panel.open()) {
            panel.close();
            return;
        }
        if (locked) unlock.setVisibility(unlock.isShown() ? View.GONE : View.VISIBLE);
        else controls.setVisibility(controls.isShown() ? View.GONE : View.VISIBLE);
        hideLater();
    }

    private final Runnable hide =
            () -> {
                if (!dragging && ready() && service.engine.playing()) {
                    controls.setVisibility(View.GONE);
                    unlock.setVisibility(View.GONE);
                }
            };

    void hideLater() {
        handler.removeCallbacks(hide);
        handler.postDelayed(hide, 4000);
    }

    private final Runnable clear = () -> feedback.setVisibility(View.GONE);

    void message(String value) {
        feedback.setText(value);
        feedback.setVisibility(View.VISIBLE);
        handler.removeCallbacks(clear);
        handler.postDelayed(clear, 1000);
    }

    void jump(int direction) {
        if (!ready()) return;
        int seconds = direction * app().settings.get(Preferences.SKIP);
        service.session.seek(service.engine.position() + seconds * 1000L);
        message(getString(R.string.seconds_short, Texts.signed(this, seconds)));
    }

    private ImageButton tool(int icon, int description, Runnable action) {
        return icon(
                icon,
                description,
                () -> {
                    if (ready()) action.run();
                    hideLater();
                });
    }

    private void buildControls() {
        LinearLayout header = box(false);
        pad(header, 6, 6);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::finish));
        title = heading(getString(R.string.app_name), 16);
        single(title);
        flex(header, title);
        header.addView(tool(
                        R.drawable.ic_queue,
                        R.string.queue,
                        () -> {
                            if (live() != null) layer.browse();
                            else menus.queue();
                        }));
        header.addView(icon(R.drawable.ic_pip, R.string.picture_in_picture, this::pip));
        header.addView(tool(
                        R.drawable.ic_more,
                        R.string.more,
                        () -> {
                            if (live() != null) layer.menu();
                            else menus.more();
                        }));
        controls.addView(
                header, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP));

        transport = box(false);
        transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        skips = new SkipButton[] {new SkipButton(this, -1), new SkipButton(this, 1)};
        transport.addView(tool(R.drawable.ic_prev, R.string.previous, () -> service.step(-1)));
        for (SkipButton skip : skips) {
            if (skip == skips[1]) {
                play = tool(R.drawable.ic_pause, R.string.pause, () -> service.toggle());
                play.setColorFilter(INK);
                play.setBackground(tile(MINT, 38));
                pad(play, 18, 18);
                play.setScaleType(ImageView.ScaleType.FIT_CENTER);
                transport.addView(play, dp(66), dp(66));
            }
            transport.addView(skip, dp(64), dp(52));
        }
        transport.addView(tool(R.drawable.ic_next, R.string.next, () -> service.step(1)));
        controls.addView(
                transport,
                new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));

        footer = box(true);
        pad(footer, 10, 6);
        timeline = box(false);
        timeline.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        position = text("00:00", 13, WHITE);
        duration = text("00:00", 13, WHITE);
        seek = new SeekBar(this);
        seek.setMax(10000);
        seek.setContentDescription(getString(R.string.position));
        seek.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {
                        dragging = true;
                    }

                    public void onProgressChanged(SeekBar s, int i, boolean user) {
                        if (user && ready())
                            position.setText(Playback.time(service.engine.duration() * i / 10000));
                    }

                    public void onStopTrackingTouch(SeekBar s) {
                        if (ready())
                            service.session.seek(
                                    service.engine.duration() * s.getProgress() / 10000);
                        dragging = false;
                        hideLater();
                    }
                });
        timeline.addView(position);
        flex(timeline, seek);
        timeline.addView(duration);
        footer.addView(timeline, MATCH_PARENT, dp(36));
        LinearLayout options = box(false);
        speed = heading(Texts.speed(this, 1), 15);
        speed.setContentDescription(getString(R.string.speed));
        speed.setMinHeight(dp(48));
        speed.setOnClickListener(
                v -> {
                    if (ready()) menus.speed();
                });
        flex(options, icon(R.drawable.ic_lock, R.string.lock, () -> lock(true)));
        flex(options, speed);
        flex(options, tool(R.drawable.ic_sound, R.string.audio, () -> menus.tracks(false)));
        flex(options, tool(R.drawable.ic_cc, R.string.subtitles, captions::show));
        flex(options, tool(R.drawable.ic_scale, R.string.scale, menus::scale));
        flex(options, icon(R.drawable.ic_rotate, R.string.rotate, this::rotate));
        footer.addView(options, MATCH_PARENT, WRAP_CONTENT);
        controls.addView(
                footer, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));
    }

    private final Runnable update =
            new Runnable() {
                public void run() {
                    render();
                    handler.postDelayed(this, 350);
                }
            };

    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (subtitles != null && subtitles.moving()) subtitles.endMoving();
        else if (panel != null && panel.open()) panel.close();
        else if (!layer.back()) super.onBackPressed();
    }

    private void render() {
        layer.render(footer.getHeight());
        boolean broadcast = service != null && service.live.channel();
        for (View view : new View[] {skips[0], skips[1], timeline, speed})
            view.setVisibility(broadcast ? View.GONE : View.VISIBLE);
        transport.setTranslationY(layer.lift(transport));
        if (!ready()) return;
        VideoEngine engine = service.engine;
        Session session = service.session;
        Video video = service.current();
        boolean playing = session.active(), failed = session.failure() != null;
        stage.setKeepScreenOn(playing);
        if (failed) panel.close();
        boolean quiet = locked || panel.open() || isInPictureInPictureMode();
        if ((failed || session.ended()) && !quiet) controls.setVisibility(View.VISIBLE);
        notice.render(session, PlaybackStatus.text(this, session), quiet);
        transport.setVisibility(failed ? View.INVISIBLE : View.VISIBLE);
        if (live() != null) title.setText(service.live.request().title());
        else if (video != null) title.setText(Texts.title(this, video));
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(getString(playing ? R.string.pause : R.string.play));
        speed.setText(Texts.speed(this, engine.speed()));
        subtitles.ratio(ratio(engine));
        // The controls and panels must not lie above the text.
        subtitles.free(
                panel.open() ? panel.getChildAt(0) : controls.isShown() && !locked ? footer : null);
        long length = engine.duration(), time = Math.max(0, engine.position());
        if (!dragging) {
            position.setText(Playback.time(time));
            duration.setText(length > 0 ? Playback.time(length) : " — ");
            seek.setEnabled(length > 0 && engine.seekable());
            seek.setProgress(length > 0 ? (int) (time * 10000 / length) : 0);
        }
    }

    private static float ratio(MediaEngine engine) {
        for (Track track : engine.tracks(Track.Kind.VIDEO))
            if (track.height() > 0) return (float) track.width() / track.height();
        return 0;
    }

    public boolean onKeyDown(int key, KeyEvent e) {
        if (!locked && live() != null && layer.key(key)) return true;
        if (!locked && ready()) {
            if (key == KeyEvent.KEYCODE_SPACE) {
                service.toggle();
                return true;
            }
            // Left and right move between the buttons of the error message.
            if (service.session.failure() != null || panel.open()) return super.onKeyDown(key, e);
            if (key == KeyEvent.KEYCODE_DPAD_LEFT) {
                jump(-1);
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                jump(1);
                return true;
            }
        }
        return super.onKeyDown(key, e);
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result == RESULT_OK) captions.result(request, data);
    }
}
