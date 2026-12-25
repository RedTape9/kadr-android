package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class PlayerActivity extends Screen {
    /** Plays from the private area and leaves no trace. */
    static final String PRIVATE = "private";

    private static final int HIDE = 4000;

    /** Dark enough for white signs on a white picture; text gets {@link #EDGE} on top of it. */
    static final int SHADE = 0x78000000, EDGE = 0x48000000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    final Skips skips = new Skips();
    private GestureSurface stage;
    private FrameLayout surface, controls;
    private LinearLayout transport, timeline, footer;
    private PlayerNotice notice;
    private EpisodeCards cards;
    private ImageButton play, unlock;
    private TextView title, position, duration, speed, feedback;
    private SeekBar seek;
    private SkipButton[] skipButtons;
    private boolean locked, bound, started, dragging, restored, pending = true;
    private PlayerMenus menus;
    CaptionView subtitles;
    PlayerPanel panel;
    private SmallWindow window;
    private FrameRate rate;
    private PlayerKeys keys;
    private KidsLayer kids;
    StatisticsOverlay statistics;
    SeekPreview preview;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LiveLayer layer;
    private CastButton cast;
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

    /** The video decides how bright it is. */
    @Override
    Theming wanted() {
        return super.wanted().dark();
    }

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
        controls.setBackgroundColor(SHADE);
        safeArea(controls);
        stage.addView(controls);
        menus = new PlayerMenus(this);
        window = new SmallWindow(this);
        rate = new FrameRate(this);
        keys = new PlayerKeys(this, menus);
        touches(new LiveGestures(this, stage));
        buildControls();
        layer = new LiveLayer(this, menus, stage, controls);
        notice = new PlayerNotice(this, stage);
        cards = new EpisodeCards(this, stage);
        statistics = new StatisticsOverlay(this, stage);
        preview = new SeekPreview(this, stage);
        panel = new PlayerPanel(this);
        stage.addView(panel);
        feedback = heading("", 16);
        pad(feedback, 18, 12);
        feedback.setBackground(tile(0xdf202527, 12));
        feedback.setVisibility(View.GONE);
        stage.addView(
                feedback, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        unlock = icon(R.drawable.ic_unlock, R.string.unlock, () -> lock(false));
        unlock.setBackground(tile(palette.surface(), 30));
        unlock.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp =
                new FrameLayout.LayoutParams(dp(54), dp(54), Gravity.END | Gravity.CENTER_VERTICAL);
        lp.setMarginEnd(dp(18));
        stage.addView(unlock, lp);
        kids = new KidsLayer(this);
        stage.addView(kids);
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
        // Starts again as soon as the lock screen is gone.
        if (app().lock.locked()) return;
        String on = service.session.current();
        if (!pending && app().iptv.parental.hides(on)) {
            app().iptv.parental.open(this, on, this::goOn, this::finish);
            return;
        }
        service.engine.attach(surface);
        subtitles.follow(service.captions);
        service.engine.findRenderers(true);
        if (!pending) return;
        pending = false;
        service.endMulti();
        String uri = getIntent().getDataString();
        app().iptv.parental.open(this, uri, () -> startSession(uri), this::finish);
    }

    /** The PIN was entered for what the service has stopped meanwhile. */
    private void goOn() {
        if (service == null) return;
        startForegroundService(new Intent(this, PlaybackService.class));
        startSession();
    }

    private void startSession(String uri) {
        if (service == null) return;
        Session session = service.session;
        boolean resume = restored || resuming();
        if (LiveLayer.wanted(getIntent())) {
            if (!restored || !service.live.active()) layer.start();
        } else if (PRIVATE.equals(getIntent().getAction())) {
            if (!app().privacy.unlocked()) {
                finish();
                return;
            }
            AppLock.secure(getWindow(), true);
            service.live.stop();
            if (!restored || session.current() == null) session.start(app().queue, uri);
        } else if (uri == null) {
            // The notification outlived the channel it belonged to.
            if (session.current() == null) {
                finish();
                return;
            }
        } else if (!resume || session.current() == null) {
            service.live.stop();
            if (app().library.get(uri) == null) app().library.visit(java.util.Map.of(uri, ""));
            session.start(queue(uri), uri);
        }
        startForegroundService(new Intent(this, PlaybackService.class));
        render();
        hideLater();
    }

    /** Playlists keep their order; everything else is joined by the rest of its folder. */
    private List<String> queue(String uri) {
        List<String> given = new ArrayList<>(app().queue);
        given.removeIf(app().iptv.parental::hides);
        if (!app().settings.get(EpisodePreferences.FOLDER)) return given;
        for (String name : app().playlists.names())
            if (app().playlists.items(name).equals(given)) return given;
        Map<String, String> titles = new HashMap<>();
        for (Video video : app().library.list("", false)) titles.put(video.uri(), video.title());
        return SeriesRules.queue(given, uri, titles);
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
        if (app().player != null) app().player.mini = false;
        if (service != null) connect();
        handler.post(update);
    }

    protected void onResume() {
        super.onResume();
        if (skipButtons != null) for (SkipButton skip : skipButtons) skip.refresh();
    }

    protected void onStop() {
        started = false;
        handler.removeCallbacks(update);
        if (service != null) {
            subtitles.follow(null);
            if (service.secret() && !isChangingConfigurations()) {
                // Nothing private goes on out of sight.
                service.stopPlayback();
                finish();
            }
            if (!service.continues() && !service.mini) service.pause();
            service.engine.findRenderers(false);
            rate.reset();
            service.engine.detach(surface);
            boolean goesOn =
                    service.mini || service.continues() && service.session.needsAudio();
            if (isFinishing() && !goesOn) service.stopPlayback();
        }
        super.onStop();
    }

    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (menus != null) menus.close();
        worker.shutdownNow();
        if (preview != null) preview.close();
        if (bound) unbindService(connection);
        super.onDestroy();
    }

    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (ready()) service.engine.resized();
    }

    public void onPictureInPictureModeChanged(boolean pip, Configuration config) {
        super.onPictureInPictureModeChanged(pip, config);
        if (pip) panel.close();
        controls.setVisibility(pip ? View.GONE : View.VISIBLE);
        if (pip) layer.back();
        unlock.setVisibility(View.GONE);
        if (!pip && locked && !kids.active()) lock(true);
        if (!pip) {
            immersive();
            hideLater();
        }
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

    View videoArea() {
        return surface;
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
        if (value) panel.close();
        controls.setVisibility(value ? View.GONE : View.VISIBLE);
        if (!stage.isInTouchMode()) (value ? unlock : play).requestFocus();
        hideLater();
    }

    /** The controls make room for a panel. */
    void panelChanged() {
        controls.setVisibility(panel.open() || locked ? View.GONE : View.VISIBLE);
        if (!panel.open()) pageLeft();
        render();
        hideLater();
    }

    /** Moves the picture to the middle of what a panel at the bottom leaves free. */
    void lift(int covered) {
        surface.setTranslationY(-covered / 2f);
    }

    /** Whoever changed something there may have waited for the end. */
    void pageLeft() {
        menus.subtitles.closed();
    }

    /** Back to the library, which goes on showing the video if that is wanted. */
    private void leave() {
        if (ready()
                && !kids.active()
                && !service.secret()
                && !isTaskRoot()
                && !service.session.ended()
                && service.session.failure() == null
                && app().settings.get(Preferences.MINI_PLAYER)) service.mini = true;
        finish();
    }

    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        window.leaving();
    }

    /** Kids mode has started or ended. */
    void kidsChanged() {
        locked = kids.active();
        lock(locked);
        unlock.setVisibility(View.GONE);
        // Buttons below must not be reachable with keys or by screen readers.
        for (int i = 0; i < stage.getChildCount(); i++)
            if (stage.getChildAt(i) != kids)
                stage.getChildAt(i)
                        .setImportantForAccessibility(
                                locked
                                        ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                        : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }

    private boolean kept(Setting<Boolean> lock) {
        return kids != null && kids.active() && app().settings.get(lock);
    }

    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean volume =
                key == KeyEvent.KEYCODE_VOLUME_UP
                        || key == KeyEvent.KEYCODE_VOLUME_DOWN
                        || key == KeyEvent.KEYCODE_VOLUME_MUTE;
        if (volume && kept(KidsPreferences.LOCK_VOLUME)) return true;
        // Whoever is moving between the buttons still needs them.
        if (controls != null) hideLater();
        int change = key == KeyEvent.KEYCODE_VOLUME_UP ? 5 : -5;
        if (volume && key != KeyEvent.KEYCODE_VOLUME_MUTE && elsewhere(event, change)) return true;
        return super.dispatchKeyEvent(event);
    }

    private boolean elsewhere(KeyEvent event, int change) {
        if (cast == null || !ready() || service.engine.renderer() == null) return false;
        return event.getAction() != KeyEvent.ACTION_DOWN || cast.volume(change);
    }

    /** Whether the volume belongs to another device; tells so if it cannot be changed here. */
    boolean volumeElsewhere() {
        return cast.volume(0);
    }

    void menu(MediaEngine.Capability needed, Runnable menu) {
        if (cast.allows(needed)) menu.run();
    }

    @SuppressWarnings({"deprecation", "MissingSuperCall"})
    public void onBackPressed() {
        if (kept(KidsPreferences.LOCK_BACK)) return;
        if (subtitles != null && subtitles.moving()) {
            subtitles.endMoving();
            return;
        }
        if (panel != null && panel.open()) panel.back();
        else if (layer == null || !layer.back()) leave();
    }

    void tap() {
        if (kids.active()) return;
        if (panel.open()) {
            panel.close();
            return;
        }
        if (locked) unlock.setVisibility(unlock.isShown() ? View.GONE : View.VISIBLE);
        else show(!controls.isShown());
        if (locked && unlock.isShown() && !stage.isInTouchMode()) unlock.requestFocus();
        hideLater();
    }

    private void show(boolean visible) {
        boolean focused = controls.hasFocus();
        controls.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (focused && !visible && !stage.isInTouchMode()) stage.requestFocus();
    }

    /** Whether the arrow keys are moving between the buttons of the player. */
    boolean controlled() {
        return controls.isShown() && controls.hasFocus();
    }

    /** Whether something on top of the video needs the arrow keys and the mouse. */
    boolean occupied() {
        return panel.open()
                || live() != null && layer.browsing()
                || cards.focused()
                || ready() && service.session.failure() != null;
    }

    /** Lets the arrow keys reach the buttons of the player. */
    void control() {
        show(true);
        render();
        play.requestFocus();
        hideLater();
    }

    void reveal() {
        show(true);
        hideLater();
    }

    void shrink() {
        window.enter();
    }

    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return super.dispatchGenericMotionEvent(event) || keys != null && keys.mouse(event);
    }

    private final Runnable hide =
            () -> {
                if (!dragging && ready() && service.engine.playing() && !explored()) {
                    show(false);
                    unlock.setVisibility(View.GONE);
                }
            };

    void hideLater() {
        handler.removeCallbacks(hide);
        int wait = HIDE;
        if (Build.VERSION.SDK_INT >= 29)
            wait =
                    getSystemService(AccessibilityManager.class)
                            .getRecommendedTimeoutMillis(
                                    HIDE, AccessibilityManager.FLAG_CONTENT_CONTROLS);
        handler.postDelayed(hide, wait);
    }

    /** Buttons must not vanish while a screen reader is going through them. */
    private boolean explored() {
        return getSystemService(AccessibilityManager.class).isTouchExplorationEnabled();
    }

    private final Runnable clear = () -> feedback.setVisibility(View.GONE);

    void message(String value) {
        feedback.setText(value);
        feedback.setVisibility(View.VISIBLE);
        handler.removeCallbacks(clear);
        handler.postDelayed(clear, 1000);
    }

    /** Stays until it is replaced or taken away with null. */
    void hold(String value) {
        if (value != null) message(value);
        handler.removeCallbacks(clear);
        if (value == null) clear.run();
    }

    void jump(int direction) {
        if (!ready()) return;
        service.session.seek(
                skips.jump(
                        direction,
                        app().settings.get(Preferences.SKIP),
                        Math.max(0, service.engine.position()),
                        service.engine.duration(),
                        SystemClock.uptimeMillis()));
        message(getString(R.string.seconds_short, Texts.signed(this, skips.total())));
    }

    /** Lets another layer decide what touches on the video do. */
    void touches(TouchLayer layer) {
        stage.layer(layer);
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
        header.setBackgroundColor(EDGE);
        header.addView(icon(R.drawable.ic_back, R.string.back, this::leave));
        title = heading(getString(R.string.app_name), 16);
        single(title);
        flex(header, title);
        header.addView(
                tool(
                        R.drawable.ic_queue,
                        R.string.queue,
                        () -> {
                            if (live() != null) layer.browse();
                            else menus.playback.queue();
                        }));
        header.addView(cast = new CastButton(this));
        if (!Tv.is(this) || window.supported())
            header.addView(icon(R.drawable.ic_pip, R.string.picture_in_picture, window::enter));
        header.addView(
                tool(
                        R.drawable.ic_more,
                        R.string.more,
                        () -> {
                            if (live() != null) layer.menu();
                            else menus.playback.show();
                        }));
        controls.addView(
                header, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP));

        transport = box(false);
        transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        skipButtons =
                new SkipButton[] {new SkipButton(this, -1), new SkipButton(this, 1)};
        transport.addView(tool(R.drawable.ic_prev, R.string.previous, () -> service.step(-1)));
        for (SkipButton skip : skipButtons) {
            if (skip == skipButtons[1]) {
                play = tool(R.drawable.ic_pause, R.string.pause, () -> service.toggle());
                play.setColorFilter(palette.onAccent());
                play.setBackground(tile(palette.accent(), 38));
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
        footer.setBackgroundColor(EDGE);
        timeline = box(false);
        timeline.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        position = text("00:00", 13, palette.text());
        duration = text("00:00", 13, palette.text());
        seek = new SeekBar(this);
        seek.setMax(10000);
        Spoken.value(
                seek,
                getString(R.string.position),
                () ->
                        Spoken.position(
                                this,
                                Math.max(0, service.engine.position()),
                                service.engine.duration()));
        // The timeline says the same in words.
        position.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        duration.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        seek.setOnSeekBarChangeListener(
                new SeekBar.OnSeekBarChangeListener() {
                    public void onStartTrackingTouch(SeekBar s) {
                        dragging = true;
                        transport.setVisibility(View.INVISIBLE);
                    }

                    public void onProgressChanged(SeekBar s, int i, boolean user) {
                        if (!user || !ready()) return;
                        long time = service.engine.duration() * i / 10000;
                        position.setText(Playback.time(time));
                        if (dragging) preview.show(time, thumb());
                        else service.session.seek(time);
                    }

                    public void onStopTrackingTouch(SeekBar s) {
                        if (ready())
                            service.session.seek(
                                    service.engine.duration() * s.getProgress() / 10000);
                        dragging = false;
                        preview.hide();
                        hideLater();
                    }
                });
        timeline.addView(position);
        flex(timeline, seek);
        timeline.addView(duration);
        footer.addView(timeline, MATCH_PARENT, dp(48));
        LinearLayout options = box(false);
        speed = heading(Texts.speed(this, 1), 15);
        speed.setBackground(tile(0x01000000, 12));
        Spoken.value(speed, getString(R.string.speed), () -> speed.getText().toString());
        speed.setMinHeight(dp(48));
        speed.setOnClickListener(
                v -> {
                    if (ready()) menu(MediaEngine.Capability.SPEED, menus.playback::speed);
                });
        flex(options, icon(R.drawable.ic_lock, R.string.lock, () -> lock(true)));
        flex(options, speed);
        flex(options, tool(R.drawable.ic_sound, R.string.audio, () -> menu(MediaEngine.Capability.TRACKS, menus.sound::show)));
        flex(options, tool(R.drawable.ic_cc, R.string.subtitles, () -> menu(MediaEngine.Capability.EXTERNAL_SUBTITLES, menus.subtitles::show)));
        flex(options, tool(R.drawable.ic_scale, R.string.scale, () -> menu(MediaEngine.Capability.ASPECT, menus.picture::show)));
        // Nobody turns a television.
        if (!Tv.is(this))
            flex(options, icon(R.drawable.ic_rotate, R.string.rotate, this::rotate));
        footer.addView(options, MATCH_PARENT, WRAP_CONTENT);
        controls.addView(
                footer, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));
    }

    /** Distance of the finger on the timeline from the left edge. */
    private int thumb() {
        int[] bar = new int[2], left = new int[2];
        seek.getLocationInWindow(bar);
        stage.getLocationInWindow(left);
        int way = seek.getWidth() - seek.getPaddingLeft() - seek.getPaddingRight();
        return bar[0]
                - left[0]
                + seek.getPaddingLeft()
                + (int) ((long) way * seek.getProgress() / seek.getMax());
    }

    private final Runnable update =
            new Runnable() {
                public void run() {
                    render();
                    handler.postDelayed(this, 350);
                }
            };

    private void render() {
        layer.render(footer.getHeight());
        boolean broadcast = service != null && service.live.channel();
        for (View view : new View[] {skipButtons[0], skipButtons[1], timeline, speed})
            view.setVisibility(broadcast ? View.GONE : View.VISIBLE);
        transport.setTranslationY(layer.lift(transport));
        if (!ready()) return;
        kids.render(service.kids);
        VideoEngine engine = service.engine;
        Session session = service.session;
        Video video = service.current();
        boolean playing = session.active(), failed = session.failure() != null;
        stage.setKeepScreenOn(playing);
        window.update();
        rate.update();
        if (failed) panel.close();
        boolean quiet = locked || panel.open() || isInPictureInPictureMode();
        if ((failed || session.ended()) && !quiet) controls.setVisibility(View.VISIBLE);
        notice.render(session, PlaybackStatus.text(this, session), quiet);
        cards.render(quiet || broadcast);
        statistics.render(isInPictureInPictureMode());
        boolean covered = failed || session.question() > 0 || preview.shown();
        transport.setVisibility(covered ? View.INVISIBLE : View.VISIBLE);
        if (live() != null) title.setText(service.live.request().title());
        else if (service.secret()) title.setText(app().privacy.title(session.current()));
        else if (video != null) title.setText(Texts.title(this, video));
        play.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        play.setContentDescription(getString(playing ? R.string.pause : R.string.play));
        speed.setText(Texts.speed(this, engine.speed()));
        subtitles.ratio(ratio(engine));
        // The controls and panels must not lie above the text.
        subtitles.free(
                panel.open() ? panel.getChildAt(0) : controls.isShown() && !locked ? footer : null);
        cast.update();
        long length = engine.duration(), time = Math.max(0, engine.position());
        if (!dragging) {
            position.setText(Playback.time(time));
            duration.setText(length > 0 ? Playback.time(length) : " — ");
            seek.setEnabled(length > 0 && engine.seekable());
            // The arrow keys go as far as the skip buttons.
            if (length > 0)
                seek.setKeyProgressIncrement(
                        (int)
                                Math.max(
                                        1,
                                        app().settings.get(Preferences.SKIP)
                                                * 1000L
                                                * seek.getMax()
                                                / length));
            seek.setProgress(length > 0 ? (int) (time * 10000 / length) : 0);
        }
    }

    private static float ratio(MediaEngine engine) {
        for (Track track : engine.tracks(Track.Kind.VIDEO))
            if (track.height() > 0) return (float) track.width() / track.height();
        return 0;
    }

    public boolean onKeyDown(int key, KeyEvent e) {
        return keys.down(key, e != null && e.getRepeatCount() > 0) || super.onKeyDown(key, e);
    }

    /** Does something slow in the background; the result is dropped if the player has closed. */
    <T> void work(Supplier<T> slow, Consumer<T> done) {
        worker.execute(
                () -> {
                    T result = slow.get();
                    runOnUiThread(
                            () -> {
                                if (!isDestroyed() && ready()) done.accept(result);
                            });
                });
    }

    public void onRequestPermissionsResult(int request, String[] names, int[] results) {
        super.onRequestPermissionsResult(request, names, results);
        if (request == CaptureMenu.PERMISSION) menus.capture.permissionAnswered();
    }

    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result == RESULT_OK) menus.subtitles.result(request, data);
    }
}
