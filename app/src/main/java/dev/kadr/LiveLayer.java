package dev.kadr;

import static android.view.ViewGroup.LayoutParams.*;

import android.content.Intent;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;

import dev.kadr.iptv.Programme;

import java.util.*;

/**
 * What the player shows on top of a TV channel: information about the programme, the list of
 * channels, numbers being entered, and the logo of radio stations.
 */
final class LiveLayer {
    private static final String ACTION = "live";
    private static final String SOURCE = "source", KEY = "channel";
    private static final long SHOWN = 5000;
    private final PlayerActivity screen;
    private final PlayerMenus menus;
    private final FrameLayout stage;
    private final View controls;
    private final InfoBar info;
    private final TextView digits;
    private final LinearLayout radio;
    private final ImageView station;
    private final TextView song;
    private final NumberEntry number = new NumberEntry();
    private ChannelPanel panel;
    private PictureGuide guide;
    private LiveRequest shown, failed, refused;
    private long until, asked;

    LiveLayer(PlayerActivity screen, PlayerMenus menus, FrameLayout stage, View controls) {
        this.screen = screen;
        this.menus = menus;
        this.stage = stage;
        this.controls = controls;
        radio = screen.box(true);
        station = new ImageView(screen);
        radio.addView(station, screen.dp(140), screen.dp(100));
        song = screen.text("", 16, Screen.WHITE);
        song.setMaxLines(2);
        screen.pad(song, 24, 14);
        radio.addView(song, WRAP_CONTENT, WRAP_CONTENT);
        FrameLayout.LayoutParams upper =
                new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP);
        upper.topMargin = screen.dp(64);
        stage.addView(radio, stage.indexOfChild(controls), upper);
        info = new InfoBar(screen);
        stage.addView(
                info.view,
                new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM));
        digits = screen.heading("", 34);
        screen.pad(digits, 18, 10);
        digits.setBackground(screen.tile(0xdf202527, 15));
        FrameLayout.LayoutParams corner =
                new FrameLayout.LayoutParams(
                        WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.END);
        corner.setMargins(0, screen.dp(72), screen.dp(20), 0);
        stage.addView(digits, corner);
        for (View view : new View[] {radio, info.view, digits}) view.setVisibility(View.GONE);
    }

    static boolean wanted(Intent intent) {
        return ACTION.equals(intent.getAction());
    }

    /** Opens the player with an entry of a TV source. */
    static void open(Screen from, LiveRequest request) {
        from.app().live = request;
        from.startActivity(new Intent(from, PlayerActivity.class).setAction(ACTION));
    }

    /** Opens the player with a channel, also from outside of the app. */
    static Intent intent(android.content.Context context, long source, String key) {
        return new Intent(context, PlayerActivity.class)
                .setAction(ACTION)
                .putExtra(SOURCE, source)
                .putExtra(KEY, key);
    }

    /** Plays what was passed to {@link #open} or {@link #intent}. */
    void start() {
        String key = screen.getIntent().getStringExtra(KEY);
        if (key != null) {
            // A notification must not lead out of the mode for children.
            if (screen.service.kids.active()) return;
            find(screen.getIntent().getLongExtra(SOURCE, 0), key);
            return;
        }
        LiveRequest request = screen.app().live;
        if (request != null) live().play(request);
        // The system has ended the app meanwhile.
        else if (!live().active()) screen.finish();
    }

    private void find(long source, String key) {
        IptvFilter list = IptvFilter.of(IptvKind.CHANNEL).in(source);
        screen.app()
                .iptv
                .read(
                        catalog -> {
                            IptvEntry channel = catalog.find(IptvKind.CHANNEL, source, key);
                            return channel == null
                                    ? null
                                    : new LiveRequest(list, catalog.place(list, channel), channel);
                        },
                        null,
                        request -> {
                            if (screen.service == null) return;
                            if (request != null) live().play(request);
                            else if (!live().active()) screen.finish();
                        });
    }

    private LiveTv live() {
        return screen.service.live;
    }

    private void announce() {
        until = SystemClock.elapsedRealtime() + SHOWN;
    }

    /**
     * @param footer height of the controls at the bottom
     */
    void render(int footer) {
        boolean on = screen.live() != null && !screen.isInPictureInPictureMode();
        long now = SystemClock.elapsedRealtime();
        if (!on) {
            for (View view : new View[] {radio, info.view, digits}) view.setVisibility(View.GONE);
            close();
            leaveGuide();
            return;
        }
        LiveTv live = live();
        if (live.request() != shown) {
            shown = live.request();
            announce();
            if (panel != null) panel.playing(shown);
        }
        if (live.missing() && !live.channel() && failed != shown) {
            failed = shown;
            screen.toast(
                    shown.programme() == null ? R.string.iptv_gone : R.string.replay_failed);
        }
        if (live.restricted() && refused != shown) {
            refused = shown;
            LiveRequest wanted = shown;
            screen.app()
                    .iptv
                    .parental
                    .ask(
                            screen,
                            () -> {
                                refused = null;
                                if (screen.service != null) live().play(wanted);
                            });
        }
        if (live.notice())
            screen.toast(
                    screen.getString(
                            R.string.iptv_headers_missing,
                            String.join(", ", live.unsupportedHeaders())));
        enter(number.finished(now));
        digits.setText(number.text());
        digits.setVisibility(number.text().isEmpty() ? View.GONE : View.VISIBLE);
        boolean controlled = controls.getVisibility() == View.VISIBLE;
        boolean visible = live.channel() && !screen.locked() && (controlled || now < until || info.busy());
        info.view.setVisibility(visible && panel == null && guide == null ? View.VISIBLE : View.GONE);
        info.view.setTranslationY(controlled ? -footer : 0);
        if (visible) info.show(live, screen.service);
        radio.setVisibility(live.radio() && panel == null && guide == null ? View.VISIBLE : View.GONE);
        if (live.radio()) {
            IptvEntry entry = live.request().entry();
            if (!entry.logo().equals(station.getTag()))
                screen.app().logos.show(station, entry.logo(), R.drawable.ic_radio);
            String playing = screen.service.engine.info().nowPlaying();
            song.setText(playing.isEmpty() ? entry.name() : playing);
        }
    }

    /** How far up something in the middle has to go so that it does not cover the programme. */
    int lift(View middle) {
        if (info.view.getVisibility() != View.VISIBLE) return 0;
        float top = info.view.getTop() + info.view.getTranslationY();
        return Math.min(0, Math.round(top) - middle.getBottom());
    }

    private void enter(int channel) {
        if (channel < 0) return;
        live().number(
                channel,
                () -> screen.message(screen.getString(R.string.iptv_number_unknown, channel)));
    }

    /**
     * @return whether the key has done something
     */
    boolean key(int key) {
        if (panel != null || guide != null) return false;
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9)
            return digit(key - KeyEvent.KEYCODE_0);
        if (key >= KeyEvent.KEYCODE_NUMPAD_0 && key <= KeyEvent.KEYCODE_NUMPAD_9)
            return digit(key - KeyEvent.KEYCODE_NUMPAD_0);
        switch (key) {
            case KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_PAGE_UP:
                return zap(1);
            case KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_PAGE_DOWN:
                return zap(-1);
            case KeyEvent.KEYCODE_LAST_CHANNEL:
                return live().last();
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                return shift(-1);
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                return shift(1);
            case KeyEvent.KEYCODE_INFO:
                announce();
                return true;
            case KeyEvent.KEYCODE_GUIDE:
                guide();
                return true;
            default:
                return !number.text().isEmpty() || !controls.isShown() ? arrow(key) : false;
        }
    }

    private boolean shift(int direction) {
        if (!live().rewindable()) return false;
        live().rewind(direction * ShiftBar.STEP);
        announce();
        return true;
    }

    /** The arrows move the focus while there are buttons on the screen. */
    private boolean arrow(int key) {
        boolean confirm = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER;
        if (confirm && !number.text().isEmpty()) {
            enter(number.confirm());
            return true;
        }
        if (!live().channel()) return false;
        return switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP -> zap(1);
            case KeyEvent.KEYCODE_DPAD_DOWN -> zap(-1);
            case KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                browse();
                yield true;
            }
            default -> false;
        };
    }

    private boolean digit(int digit) {
        if (!live().channel()) return false;
        number.digit(digit, SystemClock.elapsedRealtime());
        digits.setText(number.text());
        digits.setVisibility(View.VISIBLE);
        return true;
    }

    private boolean zap(int direction) {
        if (!live().channel()) return false;
        live().zap(direction);
        return true;
    }

    /** Shows the channels over the running picture. */
    void browse() {
        if (panel != null || guide != null || live().request() == null) return;
        controls.setVisibility(View.GONE);
        panel = new ChannelPanel(screen, live(), this::close);
        int most = screen.dp(400);
        int width = Math.min(most, Math.round(stage.getWidth() * .88f));
        stage.addView(
                panel.view,
                new FrameLayout.LayoutParams(
                        width > 0 ? width : most, MATCH_PARENT, Gravity.START));
        panel.focus();
    }

    /** Shows the programme guide with the picture in its corner. */
    void guide() {
        if (guide != null || !live().active()) return;
        close();
        controls.setVisibility(View.GONE);
        guide = new PictureGuide(screen, stage, live(), this::leaveGuide);
    }

    /** Closes the list or guide; false if there is none. */
    boolean back() {
        if (guide == null) return close();
        guide.back();
        return true;
    }

    private void leaveGuide() {
        if (guide != null) guide.close();
        guide = null;
    }

    private boolean close() {
        if (panel == null) return false;
        stage.removeView(panel.view);
        panel = null;
        return true;
    }

    void menu() {
        LiveTv live = live();
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        java.util.function.BiConsumer<String, Runnable> row =
                (label, action) -> {
                    labels.add(label);
                    actions.add(action);
                };
        if (live.channel())
            row.accept(
                    screen.getString(R.string.iptv_last_channel),
                    () -> {
                        if (!live.last()) screen.toast(R.string.iptv_last_none);
                    });
        if (live.behind()) row.accept(screen.getString(R.string.shift_live), live::backToLive);
        List<Programme> programmes = live.programmes();
        if (live.channel() && !programmes.isEmpty()) {
            Broadcast running = new Broadcast(live.request().entry(), programmes.get(0));
            if (running.replayable(System.currentTimeMillis()))
                row.accept(
                        screen.getString(R.string.replay_start),
                        () -> live.play(LiveRequest.replay(running, true)));
        }
        if (live.channel()) RecordingActions.menu(screen, live, row);
        if (live.variants().size() > 1)
            row.accept(screen.getString(R.string.iptv_variants), this::variants);
        if (live.channel() && !live.restricted())
            row.accept(
                    screen.getString(R.string.multi_more),
                    () -> {
                        MultiActivity.open(screen, List.of(live.request().entry()));
                        screen.finish();
                    });
        row.accept(screen.getString(R.string.guide_title), this::guide);
        row.accept(screen.getString(R.string.iptv_buffer), this::buffer);
        row.accept(screen.getString(R.string.sleep_timer), menus::timer);
        if (!live.radio())
            row.accept(
                    screen.getString(
                            screen.service.background()
                                    ? R.string.background_menu_on
                                    : R.string.background_menu_off),
                    () ->
                            screen.app()
                                    .settings
                                    .set(Preferences.BACKGROUND, !screen.service.background()));
        row.accept(
                screen.getString(
                        screen.service.preferences.hardware()
                                ? R.string.decoder_auto
                                : R.string.decoder_software),
                () -> {
                    PlaybackPreferences preferences = screen.service.preferences;
                    preferences.chooseHardware(!preferences.hardware());
                    live.restart();
                });
        row.accept(screen.getString(R.string.iptv_stream_info), this::details);
        menus.choose(
                live.request().title(),
                labels.toArray(new String[0]),
                index -> actions.get(index).run());
    }

    private void variants() {
        List<IptvPlayable> variants = live().variants();
        String[] labels = new String[variants.size()];
        for (int i = 0; i < labels.length; i++) {
            String quality = variants.get(i).stream().label();
            labels[i] =
                    (i == live().variant() ? "✓  " : "")
                            + screen.getString(R.string.iptv_variant, i + 1)
                            + (quality.isEmpty() ? "" : "  ·  " + quality);
        }
        menus.choose(
                screen.getString(R.string.iptv_variants), labels, index -> live().choose(index));
    }

    private void buffer() {
        List<Integer> options = IptvPreferences.BUFFER.options();
        String[] labels = new String[options.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = IptvTexts.buffer(screen, options.get(i));
        menus.choose(
                screen.getString(R.string.iptv_buffer),
                labels,
                index -> {
                    screen.app().settings.set(IptvPreferences.BUFFER, options.get(index));
                    live().restart();
                });
    }

    private void details() {
        List<String> lines = new ArrayList<>();
        String technology = IptvTexts.technology(screen, screen.service.engine);
        if (!technology.isEmpty()) lines.add(technology);
        if (live().switchTime() >= 0)
            lines.add(
                    screen.getString(
                            R.string.iptv_switch_time,
                            Texts.fromMilliseconds(screen, live().switchTime())));
        if (!live().unsupportedHeaders().isEmpty())
            lines.add(
                    screen.getString(
                            R.string.iptv_headers_missing,
                            String.join(", ", live().unsupportedHeaders())));
        List<Programme> programmes = live().programmes();
        if (!programmes.isEmpty()) lines.add(IptvTexts.programme(screen, programmes.get(0)));
        if (lines.isEmpty()) lines.add(screen.getString(R.string.iptv_updating));
        new android.app.AlertDialog.Builder(screen)
                .setTitle(live().request().title())
                .setMessage(String.join("\n\n", lines))
                .setPositiveButton(R.string.got_it, null)
                .show();
    }
}
