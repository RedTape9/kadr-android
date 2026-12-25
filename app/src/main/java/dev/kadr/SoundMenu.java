package dev.kadr;

import android.view.View;
import android.widget.SeekBar;

import java.util.*;

/** Audio tracks and everything that changes how they sound. */
final class SoundMenu extends PlayerMenu {
    private final DelayMenu delay;

    SoundMenu(PlayerActivity screen) {
        super(screen);
        delay = new DelayMenu(screen);
    }

    void show() {
        List<Row> rows = new ArrayList<>();
        if (can(MediaEngine.Capability.EQUALIZER))
            rows.add(row(R.string.equalizer, new EqualizerMenu(screen)::show));
        rows.add(row(R.string.sound, this::sound));
        rows.add(row(R.string.audio_delay, () -> delay.show(false)));
        String device = service().audioDevice();
        if (device != null)
            rows.add(new Row(text(R.string.device_delay, device), () -> device(device)));
        rows.addAll(new TrackRows(screen).of(Track.Kind.AUDIO));
        choose(text(R.string.audio), rows);
    }

    private void sound() {
        screen.panel.show(
                text(R.string.sound),
                panel -> {
                    if (can(MediaEngine.Capability.VOLUME_BOOST)) boost(panel);
                    if (can(MediaEngine.Capability.SOUND)) {
                        toggle(
                                panel,
                                R.string.night_mode,
                                R.string.night_mode_summary,
                                SoundPreferences.NIGHT);
                        SeekBar balance = panel.slider(
                                text(R.string.balance),
                                SoundPreferences.BALANCE.min,
                                SoundPreferences.BALANCE.max,
                                SoundPreferences.BALANCE.step,
                                settings().get(SoundPreferences.BALANCE),
                                value -> Texts.balance(screen, value),
                                value -> settings().set(SoundPreferences.BALANCE, value));
                        // Left is left in every language.
                        balance.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                    }
                    if (can(MediaEngine.Capability.PROCESSING)) {
                        toggle(
                                panel,
                                R.string.mono,
                                R.string.mono_summary,
                                SoundPreferences.MONO);
                        toggle(
                                panel,
                                R.string.passthrough,
                                R.string.passthrough_summary,
                                SoundPreferences.PASSTHROUGH);
                    }
                });
    }

    private void toggle(PlayerPanel panel, int label, int summary, Setting<Boolean> setting) {
        panel.toggle(
                text(label),
                text(summary),
                settings().get(setting),
                value -> settings().set(setting, value));
    }

    private void boost(PlayerPanel panel) {
        boolean on = settings().get(SoundPreferences.BOOST);
        panel.toggle(
                text(R.string.boost, Texts.percent(screen, 2)),
                null,
                on,
                value -> {
                    if (value)
                        confirm(
                                text(R.string.boost, Texts.percent(screen, 2)),
                                text(R.string.boost_warning, Texts.percent(screen, 1)),
                                () -> boost(panel, true),
                                panel::refresh);
                    else boost(panel, false);
                });
        if (on)
            panel.slider(
                    text(R.string.boost_volume),
                    SoundPreferences.VOLUME.min,
                    SoundPreferences.VOLUME.max,
                    SoundPreferences.VOLUME.step,
                    settings().get(SoundPreferences.VOLUME),
                    value -> Texts.percent(screen, value / 100f),
                    value -> settings().set(SoundPreferences.VOLUME, value));
    }

    private void boost(PlayerPanel panel, boolean on) {
        settings().set(SoundPreferences.VOLUME, 100);
        settings().set(SoundPreferences.BOOST, on);
        panel.refresh();
    }

    private void device(String name) {
        DeviceDelays delays = new DeviceDelays(settings());
        screen.panel.show(
                text(R.string.device_delay, name),
                panel -> {
                    panel.slider(
                            text(R.string.audio_delay),
                            -DeviceDelays.LIMIT,
                            DeviceDelays.LIMIT,
                            10,
                            delays.get(name),
                            value -> Texts.milliseconds(screen, value),
                            value -> delays.set(name, value));
                    panel.action(
                            text(R.string.reset),
                            "",
                            () -> {
                                delays.set(name, 0);
                                panel.refresh();
                            });
                    panel.note(text(R.string.device_delay_hint));
                });
    }
}
